package tech.printbuddy.mobile.phone.ui.files

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.FilamentMapping
import tech.printbuddy.mobile.phone.data.model.LibraryFile
import tech.printbuddy.mobile.phone.data.model.LibraryFolder
import tech.printbuddy.mobile.phone.data.model.LibraryTag
import tech.printbuddy.mobile.phone.data.model.PlateInfo
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.WebImportUrl
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.SearchField
import tech.printbuddy.mobile.phone.ui.printers.hasPermission as userHasPermission
import java.util.Locale
import kotlin.math.roundToInt

private data class LibraryFilterKey(
    val folderId: Int?,
    val tagIds: Set<Int>,
)

private sealed interface MoveTarget {
    data class Folder(val folder: LibraryFolder) : MoveTarget
    data class File(val file: LibraryFile) : MoveTarget
}

private data class QueueRequestTarget(
    val file: LibraryFile,
    val insertAtTop: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    session: Session,
    currentUser: CurrentUser?,
    onOpenDrawer: () -> Unit,
    onOpenGyroidVault: () -> Unit,
    onOpenWebImport: () -> Unit = {},
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenPrinterFiles: ((Int, String) -> Unit)? = null,
    onOpenTrash: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val authMode = session.profile.authMode

    fun hasPermission(permission: String): Boolean =
        userHasPermission(currentUser, authMode, permission)

    var currentFolderId by remember(session) { mutableStateOf<Int?>(null) }
    var folderTree by remember(session) { mutableStateOf<List<LibraryFolder>>(emptyList()) }
    var files by remember(session) { mutableStateOf<List<LibraryFile>>(emptyList()) }
    var printers by remember(session) { mutableStateOf<List<Printer>>(emptyList()) }
    var loadedFilterKey by remember(session) { mutableStateOf<LibraryFilterKey?>(null) }
    var loading by remember(session) { mutableStateOf(true) }
    var refreshing by remember(session) { mutableStateOf(false) }
    var loadError by remember(session) { mutableStateOf<Pair<LibraryFilterKey, String>?>(null) }
    var searchQuery by remember(session) { mutableStateOf("") }
    var refreshNonce by remember(session) { mutableIntStateOf(0) }

    var uploadingFileName by remember(session) { mutableStateOf<String?>(null) }
    val uploadProgressFlow = remember(session) { MutableStateFlow<Pair<Long, Long>?>(null) }
    val uploadProgress by uploadProgressFlow.collectAsState()
    var uploadJob by remember(session) { mutableStateOf<Job?>(null) }

    var showNewFolderDialog by remember { mutableStateOf(false) }
    var renamingFolder by remember { mutableStateOf<LibraryFolder?>(null) }
    var moveTarget by remember { mutableStateOf<MoveTarget?>(null) }
    var deletingFolder by remember { mutableStateOf<LibraryFolder?>(null) }
    var deletingFile by remember { mutableStateOf<LibraryFile?>(null) }
    var queueTarget by remember { mutableStateOf<QueueRequestTarget?>(null) }
    var dialogBusy by remember { mutableStateOf(false) }
    var dialogError by remember { mutableStateOf<String?>(null) }

    var availableTags by remember(session) { mutableStateOf<List<LibraryTag>?>(null) }
    var selectedTagIds by remember(session) { mutableStateOf<Set<Int>>(emptySet()) }
    var tagsRefreshNonce by remember(session) { mutableIntStateOf(0) }

    var selectionMode by remember(session) { mutableStateOf(false) }
    var selectedFileIds by remember(session) { mutableStateOf<Set<Int>>(emptySet()) }
    var topOverflowExpanded by remember { mutableStateOf(false) }
    var bulkBusy by remember(session) { mutableStateOf(false) }

    var showManageTagsDialog by remember { mutableStateOf(false) }
    var showBulkTagsDialog by remember { mutableStateOf(false) }
    var showBulkMoveDialog by remember { mutableStateOf(false) }
    var showBulkQueueDialog by remember { mutableStateOf(false) }
    var showCreateVariantDialog by remember { mutableStateOf(false) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    var showPrinterPicker by remember { mutableStateOf(false) }
    var showStatsDialog by remember { mutableStateOf(false) }
    var detailFile by remember { mutableStateOf<LibraryFile?>(null) }
    var variantGroupTarget by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }

    fun showSnack(
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
    ) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = actionLabel,
                duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                onAction?.invoke()
            }
        }
    }

    LaunchedEffect(session) {
        printers = try {
            session.printers.list()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    LaunchedEffect(session, refreshNonce, tagsRefreshNonce) {
        try {
            val loaded = session.files.listTags()
            availableTags = loaded
            if (loaded == null) {
                if (selectedTagIds.isNotEmpty()) selectedTagIds = emptySet()
            } else {
                val validIds = loaded.mapTo(HashSet()) { it.id }
                val pruned = selectedTagIds.intersect(validIds)
                if (pruned.size != selectedTagIds.size) selectedTagIds = pruned
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Preserve previously loaded tags (or null when absent) on transient failure.
        }
    }

    val activeFilterKey = remember(currentFolderId, selectedTagIds) {
        LibraryFilterKey(folderId = currentFolderId, tagIds = selectedTagIds)
    }
    val isFilterStale = loadedFilterKey != activeFilterKey

    LaunchedEffect(session, currentFolderId, selectedTagIds, refreshNonce) {
        val targetFolder = currentFolderId
        val tagFilter = selectedTagIds
        val targetKey = LibraryFilterKey(folderId = targetFolder, tagIds = tagFilter)
        val isSameKey = loadedFilterKey == targetKey
        if (!isSameKey) {
            selectionMode = false
            selectedFileIds = emptySet()
            showBulkTagsDialog = false
            showBulkMoveDialog = false
            showBulkQueueDialog = false
            showCreateVariantDialog = false
            confirmBulkDelete = false
        }
        if (isSameKey) {
            refreshing = true
        } else {
            loading = true
        }
        loadError = null
        try {
            if (tagFilter.isNotEmpty()) {
                if (folderTree.isEmpty()) {
                    folderTree = try {
                        session.files.listFolders()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        folderTree
                    }
                }
                files = session.files.listFilesByTags(tagFilter.toList())
            } else {
                val listing = session.files.listFolder(targetFolder)
                folderTree = listing.folders
                files = listing.files
            }
            loadedFilterKey = targetKey
            val validFileIds = files.mapTo(HashSet()) { it.id }
            val prunedSelection = selectedFileIds.intersect(validFileIds)
            if (prunedSelection.size != selectedFileIds.size) {
                selectedFileIds = prunedSelection
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = formatFilesError(e, "Could not load library.")
            if (isSameKey) showSnack(msg) else loadError = targetKey to msg
        } finally {
            loading = false
            refreshing = false
        }
    }

    val flatFolders = remember(folderTree) { LibraryFolder.flatten(folderTree) }
    val folderById = remember(flatFolders) { flatFolders.associateBy { it.id } }
    val currentFolder = currentFolderId?.let { folderById[it] }

    val childFolders = remember(folderTree, flatFolders, currentFolderId) {
        val raw = if (currentFolderId == null) {
            folderTree.filter { it.parentId == null || it.parentId == 0 }.ifEmpty { folderTree }
        } else {
            val nested = flatFolders.firstOrNull { it.id == currentFolderId }?.children.orEmpty()
            nested.ifEmpty { flatFolders.filter { it.parentId == currentFolderId } }
        }
        raw.sortedBy { it.name.lowercase(Locale.US) }
    }

    val breadcrumbs = remember(folderById, currentFolderId) {
        buildBreadcrumbs(folderById, currentFolderId)
    }

    val filteredFolders = remember(childFolders, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) {
            childFolders
        } else {
            childFolders.filter { it.name.lowercase(Locale.US).contains(q) }
        }
    }

    val filteredFiles = remember(files, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        val sorted = files.sortedBy { it.displayName.lowercase(Locale.US) }
        if (q.isEmpty()) {
            sorted
        } else {
            sorted.filter { file ->
                file.displayName.lowercase(Locale.US).contains(q) ||
                    file.filename.lowercase(Locale.US).contains(q) ||
                    file.fileType.lowercase(Locale.US).contains(q) ||
                    file.tags.any { it.name.lowercase(Locale.US).contains(q) }
            }
        }
    }

    val folderWritable = currentFolder?.externalReadonly != true && currentFolder?.canWrite != false
    val canUpload = hasPermission(Permissions.LIBRARY_UPLOAD) && folderWritable
    val canCreateFolder = hasPermission(Permissions.LIBRARY_UPLOAD) && folderWritable
    val canQueue = hasPermission(Permissions.QUEUE_CREATE)
    val canEditLibrary = hasPermission(Permissions.LIBRARY_UPDATE_ALL) ||
        hasPermission(Permissions.LIBRARY_UPLOAD)
    val canOpenPrinterStorage = onOpenPrinterFiles != null &&
        hasPermission(Permissions.PRINTERS_FILES)
    val isTagFiltered = selectedTagIds.isNotEmpty()
    val displayedFolders = if (isTagFiltered) emptyList() else filteredFolders

    fun canMoveFile(file: LibraryFile): Boolean {
        if (file.isExternal) return false
        if (hasPermission(Permissions.LIBRARY_UPDATE_ALL)) return true
        return hasPermission(Permissions.LIBRARY_UPLOAD) &&
            currentUser != null &&
            file.createdById == currentUser.id
    }

    fun canDeleteFile(file: LibraryFile): Boolean {
        if (file.isExternal) return false
        if (hasPermission(Permissions.LIBRARY_DELETE_ALL)) return true
        return hasPermission(Permissions.LIBRARY_DELETE_OWN) &&
            currentUser != null &&
            file.createdById == currentUser.id
    }

    fun canRenameFolder(folder: LibraryFolder): Boolean {
        if (folder.isExternal || folder.externalReadonly) return false
        return (folder.canRename ?: folder.canWrite) && hasPermission(Permissions.LIBRARY_UPLOAD)
    }

    fun canMoveFolder(folder: LibraryFolder): Boolean {
        if (folder.isExternal || folder.externalReadonly) return false
        return folder.canWrite && hasPermission(Permissions.LIBRARY_UPDATE_ALL)
    }

    fun canDeleteFolder(folder: LibraryFolder): Boolean {
        if (folder.isExternal || folder.externalReadonly) return false
        return (folder.canDelete ?: folder.canWrite) &&
            (hasPermission(Permissions.LIBRARY_DELETE_ALL) || hasPermission(Permissions.LIBRARY_DELETE_OWN))
    }

    val selectedFiles = remember(files, selectedFileIds, isFilterStale) {
        if (isFilterStale) emptyList() else files.filter { it.id in selectedFileIds }
    }
    val movableSelectedIds = selectedFiles.filter(::canMoveFile).map { it.id }
    val deletableSelectedIds = selectedFiles.filter(::canDeleteFile).map { it.id }

    fun toggleFileSelection(fileId: Int) {
        if (isFilterStale) return
        if (!selectionMode) selectionMode = true
        selectedFileIds = if (fileId in selectedFileIds) {
            selectedFileIds - fileId
        } else {
            selectedFileIds + fileId
        }
    }

    BackHandler(enabled = selectionMode && !isFilterStale) {
        selectionMode = false
        selectedFileIds = emptySet()
    }

    DisposableEffect(session) {
        onDispose { uploadJob?.cancel() }
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val targetFolderId = currentFolderId
        val isExternalFolder = currentFolder?.isExternal == true
        uploadJob?.cancel()
        uploadingFileName = "Preparing…"
        uploadProgressFlow.value = 0L to -1L
        uploadJob = scope.launch {
            var fileName = "file"
            try {
                val (resolvedName, fileSize) = withContext(Dispatchers.IO) {
                    resolveDocumentMeta(context, uri)
                }
                fileName = resolvedName
                val isZip = WebImportUrl.isZipFilename(fileName)
                if (isZip && isExternalFolder) {
                    showSnack("Cannot extract ZIP directly into an external folder. Switch to a managed Library folder.")
                    return@launch
                }
                uploadingFileName = fileName
                uploadProgressFlow.value = 0L to (fileSize ?: -1L)
                if (isZip) {
                    val result = withContext(Dispatchers.IO) {
                        session.files.extractZip(
                            contentResolver = context.contentResolver,
                            uri = uri,
                            fileName = fileName,
                            folderId = targetFolderId,
                            preserveStructure = true,
                            createFolderFromZip = true,
                            contentType = context.contentResolver.getType(uri) ?: "application/zip",
                            contentLength = fileSize,
                            onProgress = { written, total ->
                                uploadProgressFlow.value = written to total
                            },
                        )
                    }
                    if (currentFolderId == targetFolderId) {
                        refreshNonce++
                    }
                    val count = "${result.extracted} file${if (result.extracted == 1) "" else "s"}"
                    val msg = if (result.errors.isEmpty()) {
                        "Extracted $count from $fileName."
                    } else {
                        "Extracted $count from $fileName (${result.errors.size} skipped)."
                    }
                    showSnack(msg)
                } else {
                    withContext(Dispatchers.IO) {
                        session.files.uploadFile(
                            contentResolver = context.contentResolver,
                            uri = uri,
                            fileName = fileName,
                            folderId = targetFolderId,
                            contentLength = fileSize,
                            onProgress = { written, total ->
                                uploadProgressFlow.value = written to total
                            },
                        )
                    }
                    if (currentFolderId == targetFolderId) {
                        refreshNonce++
                    }
                    showSnack("Uploaded $fileName.")
                }
            } catch (e: CancellationException) {
                showSnack("Upload cancelled.")
                throw e
            } catch (e: Exception) {
                showSnack(formatFilesError(e, "Could not upload $fileName."))
            } finally {
                uploadingFileName = null
                uploadProgressFlow.value = null
                uploadJob = null
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Library",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = "Open navigation menu",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenWebImport) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = "Web import",
                        )
                    }
                    TextButton(onClick = onOpenGyroidVault) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("GyroidVault", maxLines = 1)
                    }
                    IconButton(onClick = { refreshNonce++ }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                    Box {
                        IconButton(onClick = { topOverflowExpanded = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More options",
                            )
                        }
                        DropdownMenu(
                            expanded = topOverflowExpanded,
                            onDismissRequest = { topOverflowExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(if (selectionMode) "Exit selection" else "Select files")
                                },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Checklist, contentDescription = null)
                                },
                                enabled = selectionMode || !isFilterStale,
                                onClick = {
                                    topOverflowExpanded = false
                                    if (selectionMode) {
                                        selectionMode = false
                                        selectedFileIds = emptySet()
                                    } else if (!isFilterStale) {
                                        selectionMode = true
                                    }
                                },
                            )
                            if (availableTags != null) {
                                DropdownMenuItem(
                                    text = { Text("Manage tags") },
                                    leadingIcon = {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.Label,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        topOverflowExpanded = false
                                        showManageTagsDialog = true
                                    },
                                )
                            }
                            if (canOpenPrinterStorage) {
                                DropdownMenuItem(
                                    text = { Text("Printer storage") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.SdStorage, contentDescription = null)
                                    },
                                    onClick = {
                                        topOverflowExpanded = false
                                        showPrinterPicker = true
                                    },
                                )
                            }
                            if (onOpenTrash != null) {
                                DropdownMenuItem(
                                    text = { Text("Trash") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                                    },
                                    onClick = {
                                        topOverflowExpanded = false
                                        onOpenTrash()
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Library stats") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.BarChart, contentDescription = null)
                                },
                                onClick = {
                                    topOverflowExpanded = false
                                    showStatsDialog = true
                                },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!selectionMode && (canUpload || canCreateFolder)) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (canCreateFolder) {
                        SmallFloatingActionButton(
                            onClick = {
                                dialogError = null
                                showNewFolderDialog = true
                            },
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CreateNewFolder,
                                contentDescription = "New folder",
                            )
                        }
                    }
                    if (canUpload) {
                        ExtendedFloatingActionButton(
                            onClick = {
                                if (uploadingFileName == null) {
                                    uploadLauncher.launch(arrayOf("*/*"))
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.UploadFile,
                                    contentDescription = null,
                                )
                            },
                            text = { Text("Upload") },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            BreadcrumbBar(
                breadcrumbs = breadcrumbs,
                onSelectFolder = { folderId ->
                    if (folderId != currentFolderId || selectedTagIds.isNotEmpty()) {
                        searchQuery = ""
                        selectedTagIds = emptySet()
                        selectionMode = false
                        selectedFileIds = emptySet()
                        currentFolderId = folderId
                    }
                },
            )

            SearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = when {
                    isTagFiltered -> "Search matching files…"
                    currentFolder != null -> "Search in ${currentFolder.name}…"
                    else -> "Search library…"
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )

            val loadedTags = availableTags
            if (loadedTags != null) {
                TagFilterStrip(
                    tags = loadedTags,
                    selectedTagIds = selectedTagIds,
                    onToggleTag = { tagId ->
                        selectedTagIds = if (tagId in selectedTagIds) {
                            selectedTagIds - tagId
                        } else {
                            selectedTagIds + tagId
                        }
                    },
                    onClearTags = { selectedTagIds = emptySet() },
                    onManageTags = { showManageTagsDialog = true },
                )
            }

            if (selectionMode && !isFilterStale) {
                val allVisibleSelected = filteredFiles.isNotEmpty() &&
                    filteredFiles.all { it.id in selectedFileIds }
                FilesSelectionBar(
                    selectedCount = selectedFileIds.size,
                    allSelected = allVisibleSelected,
                    showQueue = canQueue,
                    canMove = movableSelectedIds.isNotEmpty(),
                    showTags = availableTags != null && canEditLibrary,
                    showGroupVariants = canEditLibrary,
                    canGroupVariants = selectedFileIds.size >= 2,
                    canDelete = deletableSelectedIds.isNotEmpty(),
                    busy = bulkBusy,
                    onToggleSelectAll = {
                        selectedFileIds = if (allVisibleSelected) {
                            emptySet()
                        } else {
                            filteredFiles.mapTo(LinkedHashSet()) { it.id }
                        }
                    },
                    onQueue = { showBulkQueueDialog = true },
                    onMove = { showBulkMoveDialog = true },
                    onTags = { showBulkTagsDialog = true },
                    onGroupVariants = { showCreateVariantDialog = true },
                    onDelete = { confirmBulkDelete = true },
                    onClear = {
                        selectionMode = false
                        selectedFileIds = emptySet()
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            val activeUploadName = uploadingFileName
            if (activeUploadName != null) {
                UploadProgressBanner(
                    fileName = activeUploadName,
                    progress = uploadProgress,
                    onCancel = { uploadJob?.cancel() },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }

            val activeError = loadError?.takeIf { it.first == activeFilterKey }?.second
            when {
                isFilterStale && !loading && activeError != null -> {
                    val restoreKey = remember(loadedFilterKey, availableTags, activeFilterKey) {
                        val previous = loadedFilterKey ?: return@remember null
                        val validTags = availableTags?.mapTo(HashSet()) { it.id }.orEmpty()
                        previous.copy(tagIds = previous.tagIds.intersect(validTags))
                            .takeIf { it != activeFilterKey }
                    }
                    val onRetry: () -> Unit = {
                        loadError = null
                        refreshNonce++
                    }
                    when {
                        restoreKey != null -> LibraryFilterErrorState(
                            message = activeError,
                            onRetry = onRetry,
                            secondaryLabel = "Restore previous filter",
                            onSecondary = {
                                loadError = null
                                currentFolderId = restoreKey.folderId
                                selectedTagIds = restoreKey.tagIds
                            },
                        )
                        isTagFiltered -> LibraryFilterErrorState(
                            message = activeError,
                            onRetry = onRetry,
                            secondaryLabel = "Clear tag filter",
                            onSecondary = {
                                loadError = null
                                selectedTagIds = emptySet()
                            },
                        )
                        else -> ErrorState(
                            message = activeError,
                            onRetry = onRetry,
                        )
                    }
                }
                isFilterStale || loading -> LoadingState(
                    message = if (isTagFiltered) "Loading matching files…" else "Loading library…",
                )
                else -> {
                    PullToRefreshBox(
                        isRefreshing = refreshing,
                        onRefresh = { refreshNonce++ },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        val isFolderEmpty = !isTagFiltered && childFolders.isEmpty() && files.isEmpty()
                        val isSearchEmpty = displayedFolders.isEmpty() && filteredFiles.isEmpty()
                        when {
                            isFolderEmpty -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    EmptyState(
                                        icon = Icons.Rounded.FolderOpen,
                                        title = if (currentFolder == null) {
                                            "Library is empty"
                                        } else {
                                            "Folder is empty"
                                        },
                                        subtitle = "Upload a 3MF or G-code file, create a folder, or import models from GyroidVault.",
                                        actionLabel = "Browse GyroidVault",
                                        onAction = onOpenGyroidVault,
                                        modifier = Modifier.padding(top = 48.dp, bottom = 140.dp),
                                    )
                                }
                            }
                            isSearchEmpty -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                ) {
                                    EmptyState(
                                        icon = Icons.Rounded.SearchOff,
                                        title = "No matching items",
                                        subtitle = when {
                                            isTagFiltered && searchQuery.isNotBlank() ->
                                                "Try clearing your search or tag filters."
                                            isTagFiltered ->
                                                "No files match all selected tags."
                                            else ->
                                                "Try a different search in this folder."
                                        },
                                        actionLabel = if (isTagFiltered) "Clear filters" else "Clear search",
                                        onAction = {
                                            searchQuery = ""
                                            selectedTagIds = emptySet()
                                        },
                                        modifier = Modifier.padding(top = 48.dp, bottom = 140.dp),
                                    )
                                }
                            }
                            else -> {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 6.dp,
                                        bottom = 144.dp,
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(displayedFolders, key = { "folder_${it.id}" }) { folder ->
                                        FolderRow(
                                            folder = folder,
                                            canRename = canRenameFolder(folder),
                                            canMove = canMoveFolder(folder),
                                            canDelete = canDeleteFolder(folder),
                                            onOpen = {
                                                searchQuery = ""
                                                selectionMode = false
                                                selectedFileIds = emptySet()
                                                currentFolderId = folder.id
                                            },
                                            onRename = {
                                                dialogError = null
                                                renamingFolder = folder
                                            },
                                            onMove = {
                                                dialogError = null
                                                moveTarget = MoveTarget.Folder(folder)
                                            },
                                            onDelete = { deletingFolder = folder },
                                        )
                                    }
                                    items(filteredFiles, key = { "file_${it.id}" }) { file ->
                                        val groupId = file.variantGroupId
                                        LibraryFileRow(
                                            file = file,
                                            thumbnailUrl = if (file.hasThumbnail) {
                                                session.files.thumbnailUrl(file.id)
                                            } else {
                                                null
                                            },
                                            imageLoader = session.imageLoader,
                                            selectionMode = selectionMode,
                                            selected = file.id in selectedFileIds,
                                            canQueue = canQueue,
                                            canMove = canMoveFile(file),
                                            canDelete = canDeleteFile(file),
                                            onToggleSelect = { toggleFileSelection(file.id) },
                                            onLongPress = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                selectionMode = true
                                                selectedFileIds = selectedFileIds + file.id
                                            },
                                            onOpenDetails = { detailFile = file },
                                            onOpenVariantGroup = groupId?.let { gid ->
                                                {
                                                    variantGroupTarget = gid to (
                                                        file.variantGroupEditable != false && canEditLibrary
                                                        )
                                                }
                                            },
                                            onQueue = {
                                                queueTarget = QueueRequestTarget(file, insertAtTop = false)
                                            },
                                            onPrint = {
                                                queueTarget = QueueRequestTarget(file, insertAtTop = true)
                                            },
                                            onMove = {
                                                dialogError = null
                                                moveTarget = MoveTarget.File(file)
                                            },
                                            onDelete = { deletingFile = file },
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

    if (showNewFolderDialog) {
        FolderNameDialog(
            title = "New folder",
            initialName = "",
            confirmLabel = "Create",
            busy = dialogBusy,
            errorMessage = dialogError,
            onDismiss = { if (!dialogBusy) showNewFolderDialog = false },
            onConfirm = { name ->
                scope.launch {
                    dialogBusy = true
                    dialogError = null
                    try {
                        session.files.createFolder(name = name, parentId = currentFolderId)
                        showNewFolderDialog = false
                        refreshNonce++
                        showSnack("Folder \"$name\" created.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        dialogError = formatFilesError(e, "Could not create folder.")
                    } finally {
                        dialogBusy = false
                    }
                }
            },
        )
    }

    val folderToRename = renamingFolder
    if (folderToRename != null) {
        FolderNameDialog(
            title = "Rename folder",
            initialName = folderToRename.name,
            confirmLabel = "Rename",
            busy = dialogBusy,
            errorMessage = dialogError,
            onDismiss = { if (!dialogBusy) renamingFolder = null },
            onConfirm = { name ->
                scope.launch {
                    dialogBusy = true
                    dialogError = null
                    try {
                        session.files.renameFolder(folderToRename.id, name)
                        renamingFolder = null
                        refreshNonce++
                        showSnack("Renamed to \"$name\".")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        dialogError = formatFilesError(e, "Could not rename folder.")
                    } finally {
                        dialogBusy = false
                    }
                }
            },
        )
    }

    val targetToMove = moveTarget
    if (targetToMove != null) {
        val excludedIds = remember(targetToMove, folderTree, flatFolders) {
            when (targetToMove) {
                is MoveTarget.Folder -> collectDescendantIds(targetToMove.folder, flatFolders)
                is MoveTarget.File -> emptySet()
            }
        }
        val currentParentId = when (targetToMove) {
            is MoveTarget.Folder -> targetToMove.folder.parentId?.takeIf { it > 0 }
            is MoveTarget.File -> targetToMove.file.folderId?.takeIf { it > 0 }
        }
        val destinations = remember(folderTree, excludedIds) {
            flattenFoldersWithDepth(folderTree).filter { (folder, _) ->
                folder.id !in excludedIds &&
                    !folder.isExternal &&
                    !folder.externalReadonly &&
                    folder.canWrite
            }
        }
        MoveToFolderDialog(
            title = when (targetToMove) {
                is MoveTarget.Folder -> "Move \"${targetToMove.folder.name}\""
                is MoveTarget.File -> "Move \"${targetToMove.file.displayName}\""
            },
            destinations = destinations,
            currentParentId = currentParentId,
            busy = dialogBusy,
            errorMessage = dialogError,
            onDismiss = { if (!dialogBusy) moveTarget = null },
            onSelect = { destinationId ->
                if (destinationId == currentParentId) {
                    moveTarget = null
                    return@MoveToFolderDialog
                }
                scope.launch {
                    dialogBusy = true
                    dialogError = null
                    try {
                        when (targetToMove) {
                            is MoveTarget.Folder -> {
                                // FilesRepository.moveFolder converts null -> parent_id: 0 sentinel.
                                session.files.moveFolder(targetToMove.folder.id, destinationId)
                            }
                            is MoveTarget.File -> {
                                session.files.moveFile(targetToMove.file.id, destinationId)
                            }
                        }
                        moveTarget = null
                        refreshNonce++
                        showSnack("Moved successfully.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        dialogError = formatFilesError(e, "Could not move item.")
                    } finally {
                        dialogBusy = false
                    }
                }
            },
        )
    }

    val folderToDelete = deletingFolder
    if (folderToDelete != null) {
        ConfirmDialog(
            title = "Delete folder?",
            body = "Delete \"${folderToDelete.name}\" and its contents?",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { deletingFolder = null },
            onConfirm = {
                deletingFolder = null
                scope.launch {
                    try {
                        session.files.deleteFolder(folderToDelete.id)
                        if (currentFolderId == folderToDelete.id) {
                            currentFolderId = folderToDelete.parentId?.takeIf { it > 0 }
                        }
                        refreshNonce++
                        showSnack("Folder deleted.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showSnack(formatFilesError(e, "Could not delete folder."))
                    }
                }
            },
        )
    }

    val fileToDelete = deletingFile
    if (fileToDelete != null) {
        ConfirmDialog(
            title = "Delete file?",
            body = "Move \"${fileToDelete.displayName}\" to trash?",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { deletingFile = null },
            onConfirm = {
                deletingFile = null
                scope.launch {
                    try {
                        session.files.deleteFile(fileToDelete.id)
                        refreshNonce++
                        showSnack("File moved to trash.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showSnack(formatFilesError(e, "Could not delete file."))
                    }
                }
            },
        )
    }

    val pendingQueue = queueTarget
    if (pendingQueue != null) {
        QueueFileDialog(
            session = session,
            file = pendingQueue.file,
            insertAtTop = pendingQueue.insertAtTop,
            printers = printers,
            onDismiss = { queueTarget = null },
            onQueued = {
                queueTarget = null
                showSnack(
                    message = if (pendingQueue.insertAtTop) {
                        "Queued next to print."
                    } else {
                        "Added to queue."
                    },
                    actionLabel = "View queue",
                    onAction = onOpenQueue,
                )
            },
        )
    }

    if (showManageTagsDialog) {
        ManageTagsDialog(
            session = session,
            tags = availableTags.orEmpty(),
            canEdit = canEditLibrary,
            onTagsChanged = {
                tagsRefreshNonce++
                refreshNonce++
            },
            onDismiss = { showManageTagsDialog = false },
        )
    }

    if (showBulkTagsDialog && !isFilterStale) {
        BulkAssignTagsDialog(
            session = session,
            fileIds = selectedFileIds.toList(),
            tags = availableTags.orEmpty(),
            onDone = {
                showBulkTagsDialog = false
                selectionMode = false
                selectedFileIds = emptySet()
                tagsRefreshNonce++
                refreshNonce++
                showSnack("Tags updated.")
            },
            onDismiss = { showBulkTagsDialog = false },
        )
    }

    if (showBulkMoveDialog && !isFilterStale) {
        BulkMoveDialog(
            folders = folderTree,
            onDismiss = { showBulkMoveDialog = false },
            onPickFolder = { destinationId ->
                showBulkMoveDialog = false
                val idsToMove = movableSelectedIds
                if (idsToMove.isEmpty()) return@BulkMoveDialog
                scope.launch {
                    bulkBusy = true
                    try {
                        val result = session.files.moveFiles(idsToMove, destinationId)
                        selectionMode = false
                        selectedFileIds = emptySet()
                        refreshNonce++
                        val label = if (result.moved == 1) "1 file" else "${result.moved} files"
                        val message = if (result.skipped > 0) {
                            val reason = result.skippedReasons.firstOrNull()?.reason
                            if (reason != null) {
                                "Moved $label (${result.skipped} skipped: $reason)."
                            } else {
                                "Moved $label (${result.skipped} skipped)."
                            }
                        } else {
                            "Moved $label."
                        }
                        showSnack(message)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showSnack(formatFilesError(e, "Could not move selected files."))
                    } finally {
                        bulkBusy = false
                    }
                }
            },
        )
    }

    if (showBulkQueueDialog && !isFilterStale) {
        BulkQueueDialog(
            session = session,
            fileIds = selectedFileIds.toList(),
            onDismiss = { showBulkQueueDialog = false },
            onQueued = {
                showBulkQueueDialog = false
                selectionMode = false
                selectedFileIds = emptySet()
                showSnack(
                    message = "Added to queue.",
                    actionLabel = "View queue",
                    onAction = onOpenQueue,
                )
            },
        )
    }

    if (showCreateVariantDialog && !isFilterStale) {
        CreateVariantGroupDialog(
            session = session,
            fileIds = selectedFileIds.toList(),
            onDismiss = { showCreateVariantDialog = false },
            onCreated = {
                showCreateVariantDialog = false
                selectionMode = false
                selectedFileIds = emptySet()
                refreshNonce++
                showSnack("Variant group created.")
            },
        )
    }

    if (confirmBulkDelete && !isFilterStale) {
        val idsToDelete = deletableSelectedIds
        val count = idsToDelete.size
        val body = if (count < selectedFiles.size) {
            "Move $count of ${selectedFiles.size} selected files to trash? External or read-only files will be skipped."
        } else {
            "Move $count selected file${if (count == 1) "" else "s"} to trash?"
        }
        ConfirmDialog(
            title = if (count == 1) "Delete file?" else "Delete $count files?",
            body = body,
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { confirmBulkDelete = false },
            onConfirm = {
                confirmBulkDelete = false
                if (idsToDelete.isEmpty()) return@ConfirmDialog
                scope.launch {
                    bulkBusy = true
                    try {
                        val result = session.files.bulkDelete(fileIds = idsToDelete)
                        selectionMode = false
                        selectedFileIds = emptySet()
                        refreshNonce++
                        val deleted = result.deletedFiles
                        val message = when {
                            deleted <= 0 -> "No files were moved to trash."
                            deleted < count -> "Moved $deleted of $count files to trash."
                            deleted == 1 -> "Moved 1 file to trash."
                            else -> "Moved $deleted files to trash."
                        }
                        showSnack(message)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showSnack(formatFilesError(e, "Could not delete selected files."))
                    } finally {
                        bulkBusy = false
                    }
                }
            },
        )
    }

    if (showPrinterPicker) {
        PrinterPickerDialog(
            session = session,
            onDismiss = { showPrinterPicker = false },
            onPick = { id, name ->
                showPrinterPicker = false
                onOpenPrinterFiles?.invoke(id, name)
            },
        )
    }

    if (showStatsDialog) {
        LibraryStatsDialog(
            session = session,
            onDismiss = { showStatsDialog = false },
        )
    }

    val currentDetailFile = detailFile
    if (currentDetailFile != null) {
        val variantLabel = currentDetailFile.variantGroupName?.takeIf { it.isNotBlank() }
            ?: if (currentDetailFile.variantCount > 0) {
                "${currentDetailFile.variantCount} variants"
            } else {
                null
            }
        FileDetailDialog(
            session = session,
            fileId = currentDetailFile.id,
            canEdit = canMoveFile(currentDetailFile),
            fileName = currentDetailFile.displayName,
            variantGroupId = currentDetailFile.variantGroupId,
            variantGroupLabel = variantLabel,
            onOpenVariantGroup = currentDetailFile.variantGroupId?.let { gid ->
                {
                    detailFile = null
                    variantGroupTarget = gid to (
                        currentDetailFile.variantGroupEditable != false && canEditLibrary
                        )
                }
            },
            onChanged = { refreshNonce++ },
            onDismiss = { detailFile = null },
        )
    }

    val groupTarget = variantGroupTarget
    if (groupTarget != null) {
        VariantGroupDialog(
            session = session,
            groupId = groupTarget.first,
            availableFiles = files,
            canEdit = groupTarget.second,
            onChanged = { refreshNonce++ },
            onDismiss = { variantGroupTarget = null },
        )
    }
}

@Composable
private fun LibraryFilterErrorState(
    message: String,
    onRetry: () -> Unit,
    secondaryLabel: String,
    onSecondary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(40.dp),
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(16.dp))
        FilledTonalButton(onClick = onRetry) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
            Text(text = "Retry")
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(onClick = onSecondary) {
            Text(text = secondaryLabel)
        }
    }
}

@Composable
private fun BreadcrumbBar(
    breadcrumbs: List<LibraryFolder>,
    onSelectFolder: (Int?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val atRoot = breadcrumbs.isEmpty()
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (atRoot) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                Color.Transparent
            },
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = !atRoot) { onSelectFolder(null) },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = null,
                    tint = if (atRoot) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Root",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (atRoot) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (atRoot) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
        breadcrumbs.forEachIndexed { index, folder ->
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            val isLast = index == breadcrumbs.lastIndex
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isLast) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    Color.Transparent
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isLast) { onSelectFolder(folder.id) },
            ) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isLast) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun TagFilterStrip(
    tags: List<LibraryTag>,
    selectedTagIds: Set<Int>,
    onToggleTag: (Int) -> Unit,
    onClearTags: () -> Unit,
    onManageTags: () -> Unit,
) {
    val sorted = remember(tags) { tags.sortedBy { it.name.lowercase(Locale.US) } }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selectedTagIds.isNotEmpty()) {
            AssistChip(
                onClick = onClearTags,
                label = { Text("Clear") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(AssistChipDefaults.IconSize),
                    )
                },
            )
        }
        sorted.forEach { tag ->
            val selected = tag.id in selectedTagIds
            FilterChip(
                selected = selected,
                onClick = { onToggleTag(tag.id) },
                label = {
                    Text(
                        text = if (tag.fileCount > 0) "${tag.name} (${tag.fileCount})" else tag.name,
                        maxLines = 1,
                    )
                },
                leadingIcon = if (selected) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(FilterChipDefaults.IconSize),
                        )
                    }
                } else {
                    null
                },
            )
        }
        AssistChip(
            onClick = onManageTags,
            label = { Text("Manage tags") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Label,
                    contentDescription = null,
                    modifier = Modifier.size(AssistChipDefaults.IconSize),
                )
            },
        )
    }
}

@Composable
private fun FilesSelectionBar(
    selectedCount: Int,
    allSelected: Boolean,
    showQueue: Boolean,
    canMove: Boolean,
    showTags: Boolean,
    showGroupVariants: Boolean,
    canGroupVariants: Boolean,
    canDelete: Boolean,
    busy: Boolean,
    onToggleSelectAll: () -> Unit,
    onQueue: () -> Unit,
    onMove: () -> Unit,
    onTags: () -> Unit,
    onGroupVariants: () -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasSelection = selectedCount > 0 && !busy
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$selectedCount selected",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    enabled = !busy,
                    onClick = onToggleSelectAll,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SelectAll,
                        contentDescription = if (allSelected) "Deselect all" else "Select all",
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(
                    enabled = !busy,
                    onClick = onClear,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear selection",
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showQueue) {
                    AssistChip(
                        onClick = onQueue,
                        enabled = hasSelection,
                        label = { Text("Queue") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                contentDescription = null,
                                modifier = Modifier.size(AssistChipDefaults.IconSize),
                            )
                        },
                    )
                }
                AssistChip(
                    onClick = onMove,
                    enabled = hasSelection && canMove,
                    label = { Text("Move") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.DriveFileMove,
                            contentDescription = null,
                            modifier = Modifier.size(AssistChipDefaults.IconSize),
                        )
                    },
                )
                if (showTags) {
                    AssistChip(
                        onClick = onTags,
                        enabled = hasSelection,
                        label = { Text("Tags") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Label,
                                contentDescription = null,
                                modifier = Modifier.size(AssistChipDefaults.IconSize),
                            )
                        },
                    )
                }
                if (showGroupVariants) {
                    AssistChip(
                        onClick = onGroupVariants,
                        enabled = !busy && canGroupVariants,
                        label = { Text("Group variants") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Layers,
                                contentDescription = null,
                                modifier = Modifier.size(AssistChipDefaults.IconSize),
                            )
                        },
                    )
                }
                AssistChip(
                    onClick = onDelete,
                    enabled = hasSelection && canDelete,
                    label = { Text("Delete") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(AssistChipDefaults.IconSize),
                        )
                    },
                )
            }
        }
    }
}

@Composable
internal fun UploadProgressBanner(
    fileName: String,
    progress: Pair<Long, Long>?,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    titleOverride: String? = null,
    subtitleOverride: String? = null,
    fractionOverride: Float? = null,
) {
    val written = progress?.first ?: 0L
    val total = progress?.second ?: -1L
    val hasTotal = total > 0L
    val byteFraction = if (hasTotal) (written.toFloat() / total.toFloat()).coerceIn(0f, 1f) else null
    val fraction = fractionOverride ?: byteFraction

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleOverride ?: "Uploading $fileName",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val detail = subtitleOverride ?: if (hasTotal && byteFraction != null) {
                        "${formatFileSize(written)} / ${formatFileSize(total)} (${(byteFraction * 100f).roundToInt()}%)"
                    } else {
                        formatFileSize(written)
                    }
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onCancel) {
                    Text("Cancel")
                }
            }
            if (fraction != null) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                )
            }
        }
    }
}

@Composable
private fun FolderRow(
    folder: LibraryFolder,
    canRename: Boolean,
    canMove: Boolean,
    canDelete: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val hasActions = canRename || canMove || canDelete

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val countLabel = if (folder.fileCount == 1) {
                        "1 file"
                    } else {
                        "${folder.fileCount} files"
                    }
                    Text(
                        text = countLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (folder.externalReadonly) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Read-only",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
            if (hasActions) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Folder actions",
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        if (canRename) {
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onRename()
                                },
                            )
                        }
                        if (canMove) {
                            DropdownMenuItem(
                                text = { Text("Move to folder") },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.DriveFileMove,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onMove()
                                },
                            )
                        }
                        if (canDelete) {
                            if (canRename || canMove) HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun LibraryFileRow(
    file: LibraryFile,
    thumbnailUrl: String?,
    imageLoader: ImageLoader,
    selectionMode: Boolean,
    selected: Boolean,
    canQueue: Boolean,
    canMove: Boolean,
    canDelete: Boolean,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit,
    onOpenDetails: () -> Unit,
    onOpenVariantGroup: (() -> Unit)?,
    onQueue: () -> Unit,
    onPrint: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val showPrint = canQueue && file.isPrintable
    val fromGyroidVault = file.folderName.equals("GyroidVault", ignoreCase = true) ||
        file.externalUrl?.contains("gyroidvault", ignoreCase = true) == true
    val variantLabel = if (file.variantGroupId != null) {
        file.variantGroupName?.takeIf { it.isNotBlank() }
            ?: if (file.variantCount > 0) "${file.variantCount} variants" else "Variants"
    } else {
        null
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                hapticFeedbackEnabled = false,
                onClick = {
                    when {
                        selectionMode -> onToggleSelect()
                        canQueue -> onQueue()
                        else -> onOpenDetails()
                    }
                },
                onLongClick = if (!selectionMode) onLongPress else null,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelect() },
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            LibraryThumbnail(
                url = thumbnailUrl,
                imageLoader = imageLoader,
                isModel = file.fileType.equals("3mf", ignoreCase = true) ||
                    file.fileType.equals("gcode.3mf", ignoreCase = true) ||
                    file.fileType.equals("stl", ignoreCase = true),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    if (file.fileSize > 0L) add(formatFileSize(file.fileSize))
                    file.printTimeSeconds?.takeIf { it > 0 }?.let {
                        add(DateTimeUtils.formatDurationSeconds(it.toLong()))
                    }
                    file.filamentUsedGrams?.takeIf { it > 0.0 }?.let {
                        add("${it.roundToInt()} g")
                    }
                }.joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (fromGyroidVault || file.fileType.isNotBlank() || file.isExternal || variantLabel != null) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (file.fileType.isNotBlank()) {
                            SmallFileBadge(
                                text = file.fileType.uppercase(Locale.US),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (variantLabel != null && onOpenVariantGroup != null) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = !selectionMode) { onOpenVariantGroup() },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Layers,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(11.dp),
                                    )
                                    Text(
                                        text = variantLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        if (fromGyroidVault) {
                            SmallFileBadge(
                                text = "GyroidVault",
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        } else if (file.isExternal) {
                            SmallFileBadge(
                                text = "External",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (!selectionMode) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "File actions",
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Details & photos") },
                            leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onOpenDetails()
                            },
                        )
                        if (onOpenVariantGroup != null) {
                            DropdownMenuItem(
                                text = { Text("Variant group") },
                                leadingIcon = { Icon(Icons.Rounded.Layers, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onOpenVariantGroup()
                                },
                            )
                        }
                        if (canQueue) {
                            DropdownMenuItem(
                                text = { Text("Add to queue") },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.PlaylistAdd,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onQueue()
                                },
                            )
                        }
                        if (showPrint) {
                            DropdownMenuItem(
                                text = { Text("Print") },
                                leadingIcon = { Icon(Icons.Rounded.Print, contentDescription = null) },
                                onClick = {
                                    menuExpanded = false
                                    onPrint()
                                },
                            )
                        }
                        if (canMove) {
                            DropdownMenuItem(
                                text = { Text("Move") },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.DriveFileMove,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onMove()
                                },
                            )
                        }
                        if (canDelete) {
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onDelete()
                                },
                            )
                        }
                    }
                }
            } else {
                Spacer(modifier = Modifier.width(8.dp))
            }
        }
    }
}

@Composable
internal fun LibraryThumbnail(
    url: String?,
    imageLoader: ImageLoader,
    isModel: Boolean,
) {
    var loaded by remember(url) { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Icon(
                imageVector = if (isModel) {
                    Icons.Rounded.ViewInAr
                } else {
                    Icons.AutoMirrored.Rounded.InsertDriveFile
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                onError = { loaded = false },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun SmallFileBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = containerColor,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun FolderNameDialog(
    title: String,
    initialName: String,
    confirmLabel: String,
    busy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    val trimmed = name.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Folder name") },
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
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && trimmed.isNotEmpty() && trimmed != initialName.trim(),
                onClick = { onConfirm(trimmed) },
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
        },
    )
}

@Composable
internal fun MoveToFolderDialog(
    title: String,
    destinations: List<Pair<LibraryFolder, Int>>,
    currentParentId: Int?,
    busy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onSelect: (Int?) -> Unit,
) {
    var selectedId by remember(currentParentId) { mutableStateOf(currentParentId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                DestinationRow(
                    label = "Root",
                    depth = 0,
                    isCurrent = currentParentId == null,
                    selected = selectedId == null,
                    enabled = !busy,
                    onClick = { selectedId = null },
                )
                destinations.forEach { (folder, depth) ->
                    DestinationRow(
                        label = folder.name,
                        depth = depth + 1,
                        isCurrent = currentParentId == folder.id,
                        selected = selectedId == folder.id,
                        enabled = !busy,
                        onClick = { selectedId = folder.id },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && selectedId != currentParentId,
                onClick = { onSelect(selectedId) },
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Move")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) { Text("Cancel") }
        },
    )
}

@Composable
internal fun DestinationRow(
    label: String,
    depth: Int,
    isCurrent: Boolean,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val indent = (depth.coerceAtMost(5) * 14).dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(start = indent, top = 2.dp, bottom = 2.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = { if (enabled) onClick() },
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isCurrent) {
            Text(
                text = "Current",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun QueueFileDialog(
    session: Session,
    file: LibraryFile,
    insertAtTop: Boolean,
    printers: List<Printer>,
    onDismiss: () -> Unit,
    onQueued: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var plates by remember(file.id) { mutableStateOf<List<PlateInfo>>(emptyList()) }
    var loadingPlates by remember(file.id) { mutableStateOf(true) }
    var selectedPrinterId by remember(file.id) { mutableStateOf<Int?>(null) }
    var selectedPlateId by remember(file.id) { mutableStateOf<Int?>(null) }
    var quantity by remember(file.id) { mutableIntStateOf(1) }
    var submitting by remember(file.id) { mutableStateOf(false) }
    var errorMessage by remember(file.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.id) {
        loadingPlates = true
        try {
            val response = session.files.getPlates(file.id)
            plates = response.plates
            selectedPlateId = if (response.plates.size > 1) response.plates.first().index else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            plates = emptyList()
        } finally {
            loadingPlates = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = {
            Column {
                Text(if (insertAtTop) "Print file" else "Add to queue")
                Text(
                    text = file.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Text(
                    text = "Target printer",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                        Text("Any compatible printer", style = MaterialTheme.typography.bodyMedium)
                    }
                    printers.forEach { printer ->
                        val compatible = FilamentMapping.isGcodeCompatible(
                            file.slicedForModel,
                            printer.model,
                        )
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
                                val sub = buildList {
                                    printer.model?.let { add(it) }
                                    if (!compatible) add("Model mismatch")
                                }.joinToString(" · ")
                                if (sub.isNotEmpty()) {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (compatible) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.error
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                if (loadingPlates) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Text(
                            text = "Checking plates…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (plates.size > 1) {
                    HorizontalDivider()
                    Text(
                        text = "Plate",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        plates.forEach { plate ->
                            val title = plate.name?.trim()?.takeIf { it.isNotEmpty() }
                                ?.let { "Plate ${plate.index}: $it" }
                                ?: "Plate ${plate.index}"
                            val meta = buildList {
                                plate.printTimeSeconds?.takeIf { it > 0 }?.let {
                                    add(DateTimeUtils.formatDurationSeconds(it.toLong()))
                                }
                                plate.filamentUsedGrams?.takeIf { it > 0.0 }?.let {
                                    add("${it.roundToInt()} g")
                                }
                            }.joinToString(" · ")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = !submitting) { selectedPlateId = plate.index }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selectedPlateId == plate.index,
                                    onClick = { if (!submitting) selectedPlateId = plate.index },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (meta.isNotEmpty()) {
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
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Quantity",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        enabled = !submitting && quantity > 1,
                        onClick = { quantity = (quantity - 1).coerceAtLeast(1) },
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "Decrease quantity")
                    }
                    Text(
                        text = quantity.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    IconButton(
                        enabled = !submitting && quantity < 99,
                        onClick = { quantity = (quantity + 1).coerceAtMost(99) },
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "Increase quantity")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !submitting,
                onClick = {
                    scope.launch {
                        submitting = true
                        errorMessage = null
                        try {
                            session.files.queueFile(
                                fileId = file.id,
                                printerId = selectedPrinterId,
                                quantity = quantity,
                                insertAtTop = insertAtTop,
                                plateId = selectedPlateId,
                            )
                            onQueued()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            errorMessage = formatFilesError(e, "Could not add file to queue.")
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
                Text(if (insertAtTop) "Print" else "Add to queue")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) { Text("Cancel") }
        },
    )
}

private fun buildBreadcrumbs(
    folderById: Map<Int, LibraryFolder>,
    currentFolderId: Int?,
): List<LibraryFolder> {
    if (currentFolderId == null) return emptyList()
    val path = ArrayList<LibraryFolder>()
    val visited = HashSet<Int>()
    var cursor: Int? = currentFolderId
    while (cursor != null && visited.add(cursor)) {
        val folder = folderById[cursor] ?: break
        path.add(folder)
        cursor = folder.parentId?.takeIf { it > 0 }
    }
    return path.asReversed()
}

internal fun flattenFoldersWithDepth(tree: List<LibraryFolder>): List<Pair<LibraryFolder, Int>> {
    val out = ArrayList<Pair<LibraryFolder, Int>>()
    val visited = HashSet<Int>()
    fun visit(nodes: List<LibraryFolder>, depth: Int) {
        for (node in nodes.sortedBy { it.name.lowercase(Locale.US) }) {
            if (!visited.add(node.id)) continue
            out.add(node to depth)
            if (node.children.isNotEmpty()) visit(node.children, depth + 1)
        }
    }
    visit(tree, 0)
    return out
}

private fun collectDescendantIds(
    root: LibraryFolder,
    allFolders: List<LibraryFolder>,
): Set<Int> {
    val out = HashSet<Int>()
    val byParent = allFolders.groupBy { it.parentId }
    val stack = ArrayDeque<LibraryFolder>()
    stack.add(root)
    while (stack.isNotEmpty()) {
        val node = stack.removeLast()
        if (!out.add(node.id)) continue
        node.children.forEach(stack::add)
        byParent[node.id]?.forEach(stack::add)
    }
    return out
}

internal fun resolveDocumentMeta(
    context: Context,
    uri: Uri,
    fallbackName: String = "upload.3mf",
): Pair<String, Long?> {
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
        // Fall back to URI segment when the document provider omits metadata.
    }
    val resolvedName = name
        ?: uri.lastPathSegment?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() }
        ?: fallbackName
    return resolvedName to size
}

internal fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}

internal fun formatFilesError(error: Throwable, fallback: String): String {
    val api = error as? ApiException ?: return fallback
    val detail = api.detail?.trim()?.takeIf { it.isNotEmpty() }
    if (detail != null) return detail
    return when (api.code) {
        ApiErrorCode.UNAUTHORIZED -> "Session expired. Sign in again."
        ApiErrorCode.FORBIDDEN -> "You don't have permission for this action."
        ApiErrorCode.NOT_FOUND, ApiErrorCode.ROUTE_ABSENT -> "Not found on this server."
        ApiErrorCode.NETWORK -> "Network error. Check your server connection."
        ApiErrorCode.BAD_CERTIFICATE, ApiErrorCode.CLIENT_CERT_REFUSED ->
            "TLS certificate rejected by the server."
        ApiErrorCode.EDGE_ACCESS_REQUIRED, ApiErrorCode.EDGE_ACCESS_REJECTED ->
            "Access gateway authentication required."
        else -> fallback
    }
}
