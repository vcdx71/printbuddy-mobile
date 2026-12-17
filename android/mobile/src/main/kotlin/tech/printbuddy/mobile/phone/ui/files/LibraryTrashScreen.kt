package tech.printbuddy.mobile.phone.ui.files

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.repo.TrashFile
import tech.printbuddy.mobile.phone.data.repo.TrashListing
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.printers.hasPermission

private const val TRASH_PAGE_SIZE = 100

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryTrashScreen(
    session: Session,
    currentUser: CurrentUser?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val authMode = session.profile.authMode

    // All /api/v1/library/trash endpoints use require_ownership_permission(LIBRARY_DELETE_ALL,
    // LIBRARY_DELETE_OWN); LIBRARY_PURGE gates only /library/purge/* and /library/trash/settings.
    // GET /api/v1/library/trash already scopes non-delete_all callers to rows they created.
    val canDeleteAll = hasPermission(currentUser, authMode, Permissions.LIBRARY_DELETE_ALL)
    val canManageTrash = canDeleteAll ||
        hasPermission(currentUser, authMode, Permissions.LIBRARY_DELETE_OWN)
    val canEmptyTrash = canManageTrash
    val canRestore = canManageTrash
    val canDeleteForever = canManageTrash

    var listing by remember(session) { mutableStateOf(TrashListing()) }
    var hasLoaded by remember(session) { mutableStateOf(false) }
    var loading by remember(session) { mutableStateOf(true) }
    var refreshing by remember(session) { mutableStateOf(false) }
    var loadingMore by remember(session) { mutableStateOf(false) }
    var nextOffset by remember(session) { mutableIntStateOf(0) }
    var reachedEnd by remember(session) { mutableStateOf(false) }
    var paginationStale by remember(session) { mutableStateOf(false) }
    var loadGeneration by remember(session) { mutableIntStateOf(0) }
    var loadMoreJob by remember(session) { mutableStateOf<Job?>(null) }
    var error by remember(session) { mutableStateOf<String?>(null) }
    var refreshNonce by remember(session) { mutableIntStateOf(0) }

    var busyFileId by remember(session) { mutableStateOf<Int?>(null) }
    var emptying by remember(session) { mutableStateOf(false) }
    var deletingItem by remember { mutableStateOf<TrashFile?>(null) }
    var confirmEmpty by remember { mutableStateOf(false) }

    fun showSnack(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short,
            )
        }
    }

    DisposableEffect(session) {
        onDispose { loadMoreJob?.cancel() }
    }

    LaunchedEffect(session, refreshNonce) {
        loadMoreJob?.cancel()
        loadMoreJob = null
        loadingMore = false
        val generation = loadGeneration + 1
        loadGeneration = generation
        if (hasLoaded) {
            refreshing = true
        } else {
            loading = true
        }
        error = null
        try {
            val page = session.files.listTrash(limit = TRASH_PAGE_SIZE, offset = 0)
            listing = page.copy(items = page.items.distinctBy { it.id })
            nextOffset = page.items.size
            reachedEnd = page.items.isEmpty() || page.items.size >= page.total
            paginationStale = false
            hasLoaded = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = formatFilesError(e, "Could not load trash.")
            if (hasLoaded) showSnack(msg) else error = msg
        } finally {
            if (loadGeneration == generation) {
                loading = false
                refreshing = false
            }
        }
    }

    val items = listing.items
    val isBusy = busyFileId != null || emptying
    val hasMore = !reachedEnd && items.size < listing.total && !paginationStale

    fun loadMore() {
        if (loadingMore || loading || refreshing || isBusy || !hasMore || paginationStale) return
        val generation = loadGeneration
        val requestOffset = nextOffset
        loadingMore = true
        loadMoreJob = scope.launch {
            try {
                val page = session.files.listTrash(
                    limit = TRASH_PAGE_SIZE,
                    offset = requestOffset,
                )
                if (loadGeneration != generation) return@launch
                val merged = LinkedHashMap<Int, TrashFile>(listing.items.size + page.items.size)
                for (existing in listing.items) merged[existing.id] = existing
                for (incoming in page.items) merged[incoming.id] = incoming
                val mergedList = merged.values.toList()
                val updatedOffset = requestOffset + page.items.size
                listing = listing.copy(
                    items = mergedList,
                    total = page.total,
                    retentionDays = page.retentionDays ?: listing.retentionDays,
                )
                nextOffset = updatedOffset
                reachedEnd = page.items.isEmpty() ||
                    mergedList.size >= page.total ||
                    updatedOffset >= page.total
                if (reachedEnd && mergedList.size < page.total) {
                    paginationStale = true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (loadGeneration == generation) {
                    showSnack(formatFilesError(e, "Could not load more trash."))
                }
            } finally {
                if (loadGeneration == generation) {
                    loadingMore = false
                    loadMoreJob = null
                }
            }
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    val count = listing.total.coerceAtLeast(items.size)
                    Text(if (hasLoaded && count > 0) "Trash ($count)" else "Trash")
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
                    if (canEmptyTrash && items.isNotEmpty()) {
                        IconButton(
                            enabled = !isBusy,
                            onClick = { confirmEmpty = true },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Empty trash",
                            )
                        }
                    }
                    IconButton(onClick = { refreshNonce++ }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val retentionDays = listing.retentionDays
            if (retentionDays != null && retentionDays > 0) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        val dayLabel = if (retentionDays == 1) "1 day" else "$retentionDays days"
                        Text(
                            text = "Deleted files are automatically purged after $dayLabel.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            when {
                loading && !hasLoaded -> LoadingState(message = "Loading trash…")
                error != null && !hasLoaded -> ErrorState(
                    message = error ?: "Could not load trash.",
                    onRetry = { refreshNonce++ },
                )
                else -> {
                    PullToRefreshBox(
                        isRefreshing = refreshing,
                        onRefresh = { refreshNonce++ },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (items.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                EmptyState(
                                    icon = Icons.Rounded.DeleteOutline,
                                    title = "Trash is empty",
                                    subtitle = "Deleted library files appear here until they are restored or purged.",
                                    modifier = Modifier.padding(top = 48.dp, bottom = 96.dp),
                                )
                            }
                        } else {
                            val nowMs = remember(items) { System.currentTimeMillis() }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 6.dp,
                                    bottom = 24.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(items, key = { it.id }) { item ->
                                    TrashFileRow(
                                        item = item,
                                        nowMs = nowMs,
                                        thumbnailUrl = if (!item.thumbnailPath.isNullOrBlank()) {
                                            session.files.thumbnailUrl(item.id)
                                        } else {
                                            null
                                        },
                                        imageLoader = session.imageLoader,
                                        busy = busyFileId == item.id || emptying,
                                        actionsEnabled = !isBusy,
                                        canRestore = canRestore,
                                        canDeleteForever = canDeleteForever,
                                        onRestore = {
                                            scope.launch {
                                                busyFileId = item.id
                                                paginationStale = true
                                                try {
                                                    session.files.restoreFromTrash(item.id)
                                                    refreshNonce++
                                                    showSnack("Restored \"${item.filename.ifBlank { "file" }}\".")
                                                } catch (e: CancellationException) {
                                                    throw e
                                                } catch (e: Exception) {
                                                    showSnack(formatFilesError(e, "Could not restore file."))
                                                } finally {
                                                    busyFileId = null
                                                }
                                            }
                                        },
                                        onDeleteForever = { deletingItem = item },
                                    )
                                }
                                if (hasMore || (paginationStale && !refreshing && !loading)) {
                                    item(key = "trash-load-more") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    if (paginationStale) refreshNonce++ else loadMore()
                                                },
                                                enabled = !loadingMore && !refreshing && !isBusy,
                                            ) {
                                                if (loadingMore) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(16.dp),
                                                        strokeWidth = 2.dp,
                                                    )
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(text = "Loading…")
                                                } else {
                                                    Text(
                                                        text = if (paginationStale) {
                                                            "Refresh list"
                                                        } else {
                                                            "Load more"
                                                        },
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

    val targetDelete = deletingItem
    if (targetDelete != null) {
        ConfirmDialog(
            title = "Delete permanently?",
            body = "Permanently delete \"${targetDelete.filename.ifBlank { "File #${targetDelete.id}" }}\"? This cannot be undone.",
            confirmLabel = "Delete permanently",
            destructive = true,
            onDismiss = { deletingItem = null },
            onConfirm = {
                deletingItem = null
                scope.launch {
                    busyFileId = targetDelete.id
                    paginationStale = true
                    try {
                        session.files.deleteFromTrash(targetDelete.id)
                        refreshNonce++
                        showSnack("File deleted permanently.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showSnack(formatFilesError(e, "Could not delete file."))
                    } finally {
                        busyFileId = null
                    }
                }
            },
        )
    }

    if (confirmEmpty) {
        val count = listing.total.coerceAtLeast(items.size)
        val scopeLabel = if (canDeleteAll) "trash" else "your trash"
        ConfirmDialog(
            title = "Empty trash?",
            body = "Permanently delete all $count file${if (count == 1) "" else "s"} in $scopeLabel? This cannot be undone.",
            confirmLabel = "Empty trash",
            destructive = true,
            onDismiss = { confirmEmpty = false },
            onConfirm = {
                confirmEmpty = false
                scope.launch {
                    emptying = true
                    paginationStale = true
                    try {
                        session.files.emptyTrash()
                        refreshNonce++
                        showSnack("Trash emptied.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showSnack(formatFilesError(e, "Could not empty trash."))
                    } finally {
                        emptying = false
                    }
                }
            },
        )
    }
}

@Composable
private fun TrashFileRow(
    item: TrashFile,
    nowMs: Long,
    thumbnailUrl: String?,
    imageLoader: ImageLoader,
    busy: Boolean,
    actionsEnabled: Boolean,
    canRestore: Boolean,
    canDeleteForever: Boolean,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    val displayName = item.filename.ifBlank { "File #${item.id}" }
    val deletedMs = remember(item.deletedAt) { DateTimeUtils.parseUtcEpochMillis(item.deletedAt) }
    val purgeMs = remember(item.autoPurgeAt) { DateTimeUtils.parseUtcEpochMillis(item.autoPurgeAt) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LibraryThumbnail(
                url = thumbnailUrl,
                imageLoader = imageLoader,
                isModel = isModelFilename(displayName),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildList {
                    if (item.fileSize > 0L) add(formatFileSize(item.fileSize))
                    item.folderName?.takeIf { it.isNotBlank() }?.let { add(it) }
                    item.createdByUsername?.takeIf { it.isNotBlank() }?.let { add(it) }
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
                val dateLine = buildList {
                    deletedMs?.let { ms ->
                        val rel = DateUtils.getRelativeTimeSpanString(
                            ms,
                            nowMs,
                            DateUtils.MINUTE_IN_MILLIS,
                        ).toString()
                        add("Deleted $rel")
                    }
                    purgeMs?.let { ms ->
                        val label = if (ms <= nowMs) {
                            "Purging soon"
                        } else {
                            val rel = DateUtils.getRelativeTimeSpanString(
                                ms,
                                nowMs,
                                DateUtils.MINUTE_IN_MILLIS,
                            ).toString()
                            "Purges $rel"
                        }
                        add(label)
                    }
                }.joinToString(" · ")
                if (dateLine.isNotEmpty()) {
                    Text(
                        text = dateLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canRestore) {
                        IconButton(
                            enabled = actionsEnabled,
                            onClick = onRestore,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RestoreFromTrash,
                                contentDescription = "Restore",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (canDeleteForever) {
                        IconButton(
                            enabled = actionsEnabled,
                            onClick = onDeleteForever,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteForever,
                                contentDescription = "Delete permanently",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}
