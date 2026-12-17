package tech.printbuddy.mobile.phone.ui.archive

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.ArchiveItem
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.WsEvent
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.FilamentSwatch
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.SearchField
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import tech.printbuddy.mobile.phone.ui.common.parseFilamentColor

private const val ARCHIVE_PAGE_SIZE = 30
private const val SEARCH_DEBOUNCE_MS = 300L
private const val WS_ARCHIVE_DEBOUNCE_MS = 600L

internal val ARCHIVE_COLOR_SUCCESS = Color(0xFF00AE42)
internal val ARCHIVE_COLOR_WARNING = Color(0xFFF59E0B)

private enum class ArchiveStatusFilter(val label: String) {
    ALL("All"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    STOPPED("Stopped"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveScreen(
    session: Session,
    currentUser: CurrentUser?,
    onOpenDrawer: () -> Unit,
    onOpenArchive: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var searchQuery by remember { mutableStateOf("") }
    var effectiveServerQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf(ArchiveStatusFilter.ALL) }
    var selectedPrinterId by remember { mutableStateOf<Int?>(null) }
    var printerMenuExpanded by remember { mutableStateOf(false) }

    var items by remember { mutableStateOf<List<ArchiveItem>>(emptyList()) }
    var printers by remember { mutableStateOf<List<Printer>>(emptyList()) }
    var offset by remember { mutableIntStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var loadedOnce by remember { mutableStateOf(false) }
    var wsRefreshNonce by remember { mutableIntStateOf(0) }

    val authMode = session.profile.authMode
    val canMerge = remember(currentUser, authMode) { archiveCanMerge(currentUser, authMode) }
    val canPurge = remember(currentUser, authMode) { archiveCanPurge(currentUser, authMode) }
    var overflowMenuExpanded by remember { mutableStateOf(false) }
    var mergeCount by remember(session) { mutableIntStateOf(0) }
    var dismissedMergeCount by remember(session) { mutableStateOf<Int?>(null) }
    var mergeCountNonce by remember(session) { mutableIntStateOf(0) }
    var showMergeDialog by remember { mutableStateOf(false) }
    var showPurgeDialog by remember { mutableStateOf(false) }

    val printersById = remember(printers) { printers.associateBy { it.id } }

    LaunchedEffect(searchQuery) {
        delay(SEARCH_DEBOUNCE_MS)
        val trimmed = searchQuery.trim()
        effectiveServerQuery = if (trimmed.length >= 2) trimmed else ""
    }

    suspend fun loadPage(
        reset: Boolean,
        isRefresh: Boolean = false,
        silent: Boolean = false,
        query: String = effectiveServerQuery,
        printerId: Int? = selectedPrinterId,
    ) {
        if (reset) {
            when {
                silent -> Unit
                isRefresh -> isRefreshing = true
                else -> isLoading = true
            }
        } else {
            if (isLoadingMore || !hasMore) return
            isLoadingMore = true
        }
        val requestOffset = if (reset) 0 else offset
        val hasPrinters = printers.isNotEmpty()
        try {
            val (fetched, fetchedPrinters) = withContext(Dispatchers.IO) {
                coroutineScope {
                    val pageDeferred = async {
                        if (query.length >= 2) {
                            session.archive.search(
                                query = query,
                                limit = ARCHIVE_PAGE_SIZE,
                                offset = requestOffset,
                            )
                        } else {
                            session.archive.list(
                                limit = ARCHIVE_PAGE_SIZE,
                                offset = requestOffset,
                                printerId = printerId,
                            )
                        }
                    }
                    val printersDeferred = async {
                        if (!reset && hasPrinters) {
                            null
                        } else {
                            try {
                                session.printers.list()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: ApiException) {
                                if (e.isAuthError || e.isEdgeAccessError) throw e
                                null
                            }
                        }
                    }
                    pageDeferred.await() to printersDeferred.await()
                }
            }
            val merged = if (reset) {
                fetched.distinctBy { it.id }
            } else {
                val seen = LinkedHashMap<Int, ArchiveItem>(items.size + fetched.size)
                for (row in items) seen[row.id] = row
                for (row in fetched) seen[row.id] = row
                seen.values.toList()
            }
            items = merged
            fetchedPrinters?.let { printers = it }
            offset = requestOffset + fetched.size
            hasMore = fetched.size >= ARCHIVE_PAGE_SIZE
            errorMessage = null
            loadedOnce = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = archiveFormatError(e, "Failed to load archive")
            if (loadedOnce || !reset) {
                if (!silent) scope.launch { snackbarHostState.showSnackbar(message) }
            } else {
                errorMessage = message
            }
        } finally {
            if (!silent) {
                isLoading = false
                isRefreshing = false
            }
            isLoadingMore = false
        }
    }

    LaunchedEffect(session, effectiveServerQuery, selectedPrinterId) {
        loadPage(
            reset = true,
            query = effectiveServerQuery,
            printerId = selectedPrinterId,
        )
    }

    LaunchedEffect(session.ws) {
        session.ws.events.collect { event ->
            when (event) {
                is WsEvent.ArchiveUpdated,
                is WsEvent.PrintCompleted,
                -> wsRefreshNonce++
                else -> Unit
            }
        }
    }

    LaunchedEffect(wsRefreshNonce) {
        if (wsRefreshNonce > 0 && items.size <= ARCHIVE_PAGE_SIZE) {
            delay(WS_ARCHIVE_DEBOUNCE_MS)
            loadPage(reset = true, silent = true)
            if (canMerge) mergeCountNonce++
        }
    }

    LaunchedEffect(session, canMerge, mergeCountNonce) {
        if (!canMerge) {
            mergeCount = 0
            return@LaunchedEffect
        }
        mergeCount = try {
            withContext(Dispatchers.IO) { session.archive.getMergeCount() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            0
        }
    }

    val visibleItems = remember(
        items,
        statusFilter,
        searchQuery,
        effectiveServerQuery,
        selectedPrinterId,
        printersById,
    ) {
        val localFilter = if (effectiveServerQuery.isEmpty() && searchQuery.trim().length == 1) {
            searchQuery.trim().lowercase(Locale.US)
        } else {
            null
        }
        items.filter { item ->
            val matchesStatus = when (statusFilter) {
                ArchiveStatusFilter.ALL -> true
                ArchiveStatusFilter.COMPLETED -> isCompletedStatus(item.status)
                ArchiveStatusFilter.FAILED -> isFailedStatus(item.status)
                ArchiveStatusFilter.STOPPED -> isStoppedStatus(item.status)
            }
            val matchesPrinter = effectiveServerQuery.isEmpty() ||
                selectedPrinterId == null ||
                item.printerId == selectedPrinterId
            val matchesLocal = localFilter == null ||
                item.displayName.lowercase(Locale.US).contains(localFilter) ||
                item.filename.lowercase(Locale.US).contains(localFilter) ||
                item.filamentType?.lowercase(Locale.US)?.contains(localFilter) == true ||
                item.printerId?.let { printersById[it]?.name?.lowercase(Locale.US)?.contains(localFilter) } == true
            matchesStatus && matchesPrinter && matchesLocal
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = "Open menu",
                        )
                    }
                },
                title = { Text(text = "Archive") },
                actions = {
                    IconButton(
                        onClick = {
                            if (canMerge) mergeCountNonce++
                            scope.launch { loadPage(reset = true, isRefresh = true) }
                        },
                        enabled = !isLoading && !isRefreshing,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                    if (canMerge || canPurge) {
                        Box {
                            IconButton(onClick = { overflowMenuExpanded = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "More options",
                                )
                            }
                            DropdownMenu(
                                expanded = overflowMenuExpanded,
                                onDismissRequest = { overflowMenuExpanded = false },
                            ) {
                                if (canMerge) {
                                    val mergeLabel = if (mergeCount > 0) {
                                        "Merge duplicates ($mergeCount)"
                                    } else {
                                        "Merge duplicates"
                                    }
                                    DropdownMenuItem(
                                        text = { Text(mergeLabel) },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.MergeType,
                                                contentDescription = null,
                                            )
                                        },
                                        onClick = {
                                            overflowMenuExpanded = false
                                            showMergeDialog = true
                                        },
                                    )
                                }
                                if (canPurge) {
                                    DropdownMenuItem(
                                        text = { Text("Purge archives") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteSweep,
                                                contentDescription = null,
                                            )
                                        },
                                        onClick = {
                                            overflowMenuExpanded = false
                                            showPurgeDialog = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            SearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Search prints…",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArchiveStatusFilter.entries.forEach { filter ->
                    FilterChip(
                        selected = statusFilter == filter,
                        onClick = { statusFilter = filter },
                        label = { Text(text = filter.label) },
                    )
                }
                if (printers.isNotEmpty()) {
                    val selectedPrinterName = selectedPrinterId?.let { printersById[it]?.name }
                    Box {
                        FilterChip(
                            selected = selectedPrinterId != null,
                            onClick = { printerMenuExpanded = true },
                            label = {
                                Text(
                                    text = selectedPrinterName ?: "All printers",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDropDown,
                                    contentDescription = "Filter by printer",
                                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                                )
                            },
                        )
                        DropdownMenu(
                            expanded = printerMenuExpanded,
                            onDismissRequest = { printerMenuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("All printers") },
                                trailingIcon = if (selectedPrinterId == null) {
                                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                                } else {
                                    null
                                },
                                onClick = {
                                    printerMenuExpanded = false
                                    selectedPrinterId = null
                                },
                            )
                            printers.forEach { printer ->
                                DropdownMenuItem(
                                    text = { Text(printer.name) },
                                    trailingIcon = if (selectedPrinterId == printer.id) {
                                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        printerMenuExpanded = false
                                        selectedPrinterId = printer.id
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (searchQuery.trim().length == 1) {
                Text(
                    text = "Type at least 2 characters to search all archives.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                )
            }

            if (canMerge && mergeCount > 0 && (dismissedMergeCount == null || mergeCount > (dismissedMergeCount ?: 0))) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, top = 4.dp, end = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.MergeType,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = if (mergeCount == 1) {
                                "1 group of duplicate archives"
                            } else {
                                "$mergeCount groups of duplicate archives"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(onClick = { showMergeDialog = true }) {
                            Text("Merge")
                        }
                        IconButton(
                            onClick = { dismissedMergeCount = mergeCount },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            when {
                isLoading && !loadedOnce -> LoadingState(message = "Loading archive…")
                errorMessage != null && items.isEmpty() -> ErrorState(
                    message = errorMessage.orEmpty(),
                    onRetry = { scope.launch { loadPage(reset = true) } },
                )
                else -> PullToRefreshBox(
                    isRefreshing = isRefreshing || (isLoading && loadedOnce),
                    onRefresh = {
                        if (canMerge) mergeCountNonce++
                        scope.launch { loadPage(reset = true, isRefresh = true) }
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (visibleItems.isEmpty()) {
                        val subtitle = when {
                            effectiveServerQuery.isNotEmpty() -> "No prints matched \"$effectiveServerQuery\"."
                            statusFilter != ArchiveStatusFilter.ALL && hasMore ->
                                "No ${statusFilter.label.lowercase(Locale.US)} prints in loaded pages."
                            statusFilter != ArchiveStatusFilter.ALL ->
                                "No ${statusFilter.label.lowercase(Locale.US)} prints found."
                            else -> "Completed prints will appear here."
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                        ) {
                            item(key = "empty-archive") {
                                EmptyState(
                                    icon = Icons.Rounded.Inventory2,
                                    title = "No archived prints",
                                    subtitle = subtitle,
                                    actionLabel = if (hasMore && statusFilter != ArchiveStatusFilter.ALL) "Load more" else null,
                                    onAction = if (hasMore && statusFilter != ArchiveStatusFilter.ALL) {
                                        { scope.launch { loadPage(reset = false) } }
                                    } else {
                                        null
                                    },
                                    modifier = Modifier.fillParentMaxSize(),
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(
                                items = visibleItems,
                                key = { "archive-${it.id}" },
                            ) { item ->
                                ArchiveListCard(
                                    session = session,
                                    item = item,
                                    printerName = item.printerId?.let { printersById[it]?.name ?: "Printer #$it" }
                                        ?: item.slicedForModel,
                                    is24Hour = is24Hour,
                                    onClick = { onOpenArchive(item.id) },
                                )
                            }
                            if (hasMore) {
                                item(key = "archive-load-more") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        OutlinedButton(
                                            onClick = { scope.launch { loadPage(reset = false) } },
                                            enabled = !isLoadingMore,
                                        ) {
                                            if (isLoadingMore) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    strokeWidth = 2.dp,
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Text(text = "Loading…")
                                            } else {
                                                Text(text = "Load more")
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

    if (showMergeDialog && canMerge) {
        ArchiveMergeDialog(
            session = session,
            onMerged = { outcome ->
                dismissedMergeCount = null
                mergeCountNonce++
                scope.launch {
                    loadPage(reset = true, silent = true)
                    val msg = if (outcome.skippedGroupCount == 0) {
                        if (outcome.mergedGroupCount == 1) {
                            "Merged 1 duplicate group."
                        } else {
                            "Merged ${outcome.mergedGroupCount} duplicate groups."
                        }
                    } else {
                        "Merged ${outcome.mergedGroupCount}; ${outcome.skippedGroupCount} left out."
                    }
                    snackbarHostState.showSnackbar(msg)
                }
            },
            onDismiss = { showMergeDialog = false },
        )
    }

    if (showPurgeDialog && canPurge) {
        ArchivePurgeDialog(
            session = session,
            onPurged = { result ->
                if (canMerge) mergeCountNonce++
                scope.launch {
                    loadPage(reset = true, silent = true)
                    val msg = when (result.deleted) {
                        0 -> "No archives purged."
                        1 -> "Purged 1 archive."
                        else -> "Purged ${result.deleted} archives."
                    }
                    snackbarHostState.showSnackbar(msg)
                }
            },
            onDismiss = { showPurgeDialog = false },
        )
    }
}

@Composable
private fun ArchiveListCard(
    session: Session,
    item: ArchiveItem,
    printerName: String?,
    is24Hour: Boolean,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val thumbUrl = remember(session, item.id, item.hasThumbnail) {
        if (item.hasThumbnail) session.archive.thumbnailUrl(item.id) else null
    }
    val durationLabel = remember(item.actualTimeSeconds, item.printTimeSeconds) {
        (item.actualTimeSeconds ?: item.printTimeSeconds)
            ?.takeIf { it > 0 }
            ?.let { DateTimeUtils.formatDurationSeconds(it.toLong()) }
    }
    val dateLabel = remember(item.completedAt, item.createdAt, is24Hour) {
        archiveFormatTimestamp(item.completedAt ?: item.createdAt, is24Hour)
    }
    val swatches = remember(item.filamentSlots, item.filamentColor) {
        if (item.filamentSlots.isNotEmpty()) {
            item.filamentSlots.mapNotNull { it.color?.takeIf { c -> parseFilamentColor(c) != null } }.take(5)
        } else {
            item.filamentColor.orEmpty()
                .split(',')
                .map { it.trim() }
                .filter { parseFilamentColor(it) != null }
                .take(5)
        }
    }

    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Print,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(28.dp),
                )
                if (!thumbUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = thumbUrl,
                        contentDescription = item.displayName,
                        imageLoader = session.imageLoader,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (item.isFavorite) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = "Favorite",
                            tint = ARCHIVE_COLOR_WARNING,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusChip(
                        label = archiveStatusLabel(item.status),
                        color = archiveStatusColor(item.status, colorScheme),
                    )
                    item.userVerdict?.takeIf { it.isNotBlank() }?.let { verdict ->
                        VerdictBadge(verdict = verdict)
                    }
                }

                val meta = buildList {
                    printerName?.takeIf { it.isNotBlank() }?.let(::add)
                    durationLabel?.let(::add)
                    item.filamentUsedGrams?.let { add(archiveFormatGrams(it)) }
                }.joinToString(" · ")
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (swatches.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            swatches.forEach { hex ->
                                FilamentSwatch(hex = hex, size = 12.dp)
                            }
                        }
                    }
                    if (dateLabel != null) {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun VerdictBadge(
    verdict: String,
    modifier: Modifier = Modifier,
) {
    val normalized = verdict.trim().lowercase(Locale.US)
    val (label, color, icon) = when (normalized) {
        "good" -> Triple("Good", ARCHIVE_COLOR_SUCCESS, Icons.Rounded.ThumbUp)
        "reject", "rejected", "bad" -> Triple("Rejected", MaterialTheme.colorScheme.error, Icons.Rounded.ThumbDown)
        else -> Triple(
            verdict.trim().replaceFirstChar { it.titlecase(Locale.US) },
            MaterialTheme.colorScheme.secondary,
            null,
        )
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(12.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

internal fun isCompletedStatus(status: String): Boolean =
    status.trim().lowercase(Locale.US) in setOf("completed", "complete", "finished", "finish", "success")

internal fun isFailedStatus(status: String): Boolean =
    status.trim().lowercase(Locale.US) in setOf("failed", "error")

internal fun isStoppedStatus(status: String): Boolean =
    status.trim().lowercase(Locale.US) in setOf("stopped", "cancelled", "canceled", "aborted")

internal fun archiveStatusLabel(status: String): String = when {
    isCompletedStatus(status) -> "Completed"
    isFailedStatus(status) -> "Failed"
    isStoppedStatus(status) -> "Stopped"
    status.isBlank() -> "Unknown"
    else -> status.trim().replaceFirstChar { it.titlecase(Locale.US) }
}

internal fun archiveStatusColor(status: String, colorScheme: ColorScheme): Color = when {
    isCompletedStatus(status) -> ARCHIVE_COLOR_SUCCESS
    isFailedStatus(status) -> colorScheme.error
    isStoppedStatus(status) -> ARCHIVE_COLOR_WARNING
    else -> colorScheme.outline
}

internal fun archiveFormatGrams(grams: Double): String = if (grams >= 100.0) {
    String.format(Locale.US, "%.0f g", grams)
} else {
    String.format(Locale.US, "%.1f g", grams)
}

internal fun archiveFormatTimestamp(iso: String?, is24Hour: Boolean): String? {
    val millis = DateTimeUtils.parseUtcEpochMillis(iso) ?: return null
    return DateTimeUtils.formatShortDateTime(millis, is24Hour = is24Hour)
}

internal fun archiveFormatError(error: Throwable, fallback: String): String {
    if (error !is ApiException) {
        return error.message?.takeIf { it.isNotBlank() } ?: fallback
    }
    error.detail?.takeIf { it.isNotBlank() }?.let { return it }
    return when (error.code) {
        ApiErrorCode.UNAUTHORIZED -> "Session expired. Please sign in again."
        ApiErrorCode.FORBIDDEN -> "You do not have permission for this action."
        ApiErrorCode.NOT_FOUND, ApiErrorCode.ROUTE_ABSENT -> "Not found on this server."
        ApiErrorCode.TOO_MANY_ATTEMPTS -> "Too many requests. Try again shortly."
        ApiErrorCode.NETWORK -> "Network error. Check server connection."
        ApiErrorCode.EDGE_ACCESS_REQUIRED, ApiErrorCode.EDGE_ACCESS_REJECTED -> "Edge authentication required."
        ApiErrorCode.BAD_CERTIFICATE, ApiErrorCode.CLIENT_CERT_REFUSED -> "TLS certificate error."
        else -> fallback
    }
}

internal fun archiveCanModifyOwned(
    me: CurrentUser?,
    all: String,
    own: String,
    createdById: Int?,
    authMode: AuthMode,
): Boolean {
    if (me == null || me.can(all, authMode)) return true
    if (!me.can(own, authMode)) return false
    return createdById != null && createdById == me.id
}
