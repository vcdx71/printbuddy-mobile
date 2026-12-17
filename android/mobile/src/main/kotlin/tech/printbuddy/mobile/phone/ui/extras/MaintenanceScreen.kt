package tech.printbuddy.mobile.phone.ui.extras

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.MaintenanceHistoryEntry
import tech.printbuddy.mobile.phone.data.model.MaintenanceInterval
import tech.printbuddy.mobile.phone.data.model.MaintenanceItem
import tech.printbuddy.mobile.phone.data.model.MaintenanceOverview
import tech.printbuddy.mobile.phone.data.model.MaintenanceSeverity
import tech.printbuddy.mobile.phone.data.model.MaintenanceType
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterProvider
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.MetricTile
import tech.printbuddy.mobile.phone.ui.common.SectionHeader
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class MaintenanceFilter(val label: String) {
    ALL("All"),
    DUE("Due / Overdue"),
    OK("OK"),
}

private data class PrinterMaintenanceGroup(
    val overview: MaintenanceOverview,
    val items: List<MaintenanceItem>,
)

@Composable
fun MaintenanceScreen(
    session: Session,
    currentUser: CurrentUser?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val canCreate = remember(session.profile.authMode, currentUser) {
        allowsMaintenancePermission(session, currentUser, Permissions.MAINTENANCE_CREATE)
    }
    val canUpdate = remember(session.profile.authMode, currentUser) {
        allowsMaintenancePermission(session, currentUser, Permissions.MAINTENANCE_UPDATE)
    }
    val canDelete = remember(session.profile.authMode, currentUser) {
        allowsMaintenancePermission(session, currentUser, Permissions.MAINTENANCE_DELETE)
    }

    var printers by remember(session, currentUser?.id) { mutableStateOf<List<Printer>>(emptyList()) }
    val printersById = remember(printers) { printers.associateBy { it.id } }
    var selectedPrinterId by remember(session, currentUser?.id) { mutableStateOf<Int?>(null) }
    var maintenanceTypes by remember(session, currentUser?.id) {
        mutableStateOf<List<MaintenanceType>>(emptyList())
    }
    var overviews by remember { mutableStateOf<List<MaintenanceOverview>>(emptyList()) }
    var selectedFilter by remember { mutableStateOf(MaintenanceFilter.ALL) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var hasLoaded by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeRequestId by remember { mutableIntStateOf(0) }

    var overflowExpanded by remember { mutableStateOf(false) }
    var showTypesDialog by remember { mutableStateOf(false) }
    var showAssignDialog by remember { mutableStateOf(false) }
    var isLoadingAssignData by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<MaintenanceItem?>(null) }

    var completingItem by remember { mutableStateOf<Pair<MaintenanceItem, String>?>(null) }
    var isCompleting by remember { mutableStateOf(false) }
    var completeError by remember { mutableStateOf<String?>(null) }
    var historyTarget by remember { mutableStateOf<Pair<MaintenanceItem, String>?>(null) }

    suspend fun loadOverview(
        refreshing: Boolean,
        reset: Boolean,
        printerId: Int? = selectedPrinterId,
        refreshPrinters: Boolean = false,
    ) {
        val reqId = ++activeRequestId
        if (reset) {
            overviews = emptyList()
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
            val (loaded, fetchedPrinters) = withContext(Dispatchers.IO) {
                coroutineScope {
                    val overviewsDef = async {
                        if (printerId == null) {
                            session.extras.getMaintenanceOverview()
                        } else {
                            listOfNotNull(session.extras.getPrinterMaintenance(printerId))
                        }
                    }
                    val printersDef = async {
                        if (!refreshPrinters && printers.isNotEmpty()) {
                            null
                        } else {
                            try {
                                session.printers.list()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: ApiException) {
                                if (e.isUnauthorized || e.isApiKeyOwnerDisabled || e.isEdgeAccessError) throw e
                                null
                            } catch (_: Exception) {
                                null
                            }
                        }
                    }
                    overviewsDef.await() to printersDef.await()
                }
            }
            if (reqId != activeRequestId) return
            overviews = loaded.sortedBy { it.printerName.lowercase(Locale.US) }
            val mergedPrinters = LinkedHashMap<Int, Printer>()
            for (p in (fetchedPrinters ?: printers)) {
                mergedPrinters[p.id] = p
            }
            for (ov in loaded) {
                mergedPrinters.putIfAbsent(
                    ov.printerId,
                    Printer(id = ov.printerId, name = ov.printerName, model = ov.printerModel),
                )
            }
            if (mergedPrinters.isNotEmpty()) {
                printers = mergedPrinters.values.sortedBy { it.name.lowercase(Locale.US) }
            }
            hasLoaded = true
            errorMessage = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (reqId != activeRequestId) return
            val message = extrasErrorMessage(e, "Failed to load maintenance overview.")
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

    LaunchedEffect(session, currentUser?.id, selectedPrinterId) {
        loadOverview(
            refreshing = false,
            reset = true,
            printerId = selectedPrinterId,
            refreshPrinters = printers.isEmpty(),
        )
    }

    val counts = remember(overviews) {
        var overdue = 0
        var dueSoon = 0
        var ok = 0
        var total = 0
        for (overview in overviews) {
            for (item in overview.maintenanceItems) {
                total += 1
                if (!item.enabled) continue
                when (item.severity) {
                    MaintenanceSeverity.DUE -> overdue += 1
                    MaintenanceSeverity.WARNING -> dueSoon += 1
                    MaintenanceSeverity.OK -> ok += 1
                }
            }
        }
        MaintenanceCounts(overdue = overdue, dueSoon = dueSoon, ok = ok, total = total)
    }

    val groups = remember(overviews, selectedFilter) {
        overviews.mapNotNull { overview ->
            val filtered = overview.maintenanceItems
                .filter { item ->
                    when (selectedFilter) {
                        MaintenanceFilter.ALL -> true
                        MaintenanceFilter.DUE -> item.enabled &&
                            (item.severity == MaintenanceSeverity.DUE ||
                                item.severity == MaintenanceSeverity.WARNING)
                        MaintenanceFilter.OK -> item.enabled &&
                            item.severity == MaintenanceSeverity.OK
                    }
                }
                .sortedWith(
                    compareBy<MaintenanceItem>(
                        { if (it.enabled) 0 else 1 },
                        {
                            when (it.severity) {
                                MaintenanceSeverity.DUE -> 0
                                MaintenanceSeverity.WARNING -> 1
                                MaintenanceSeverity.OK -> 2
                            }
                        },
                        { it.remaining },
                        { it.maintenanceTypeName.lowercase(Locale.US) },
                    ),
                )
            if (filtered.isEmpty()) null else PrinterMaintenanceGroup(overview, filtered)
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Maintenance",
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
                                loadOverview(
                                    refreshing = true,
                                    reset = false,
                                    refreshPrinters = true,
                                )
                            }
                        },
                        enabled = !isLoading && !isRefreshing,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { overflowExpanded = true },
                            enabled = !isLoadingAssignData,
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
                                text = { Text(text = "Manage types") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Tune,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    overflowExpanded = false
                                    showTypesDialog = true
                                },
                            )
                            if (canCreate) {
                                DropdownMenuItem(
                                    text = { Text(text = "Assign to printer") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        overflowExpanded = false
                                        scope.launch {
                                            isLoadingAssignData = true
                                            try {
                                                val (fetchedTypes, fetchedPrinters) = withContext(Dispatchers.IO) {
                                                    coroutineScope {
                                                        val tDef = async {
                                                            session.extras.listMaintenanceTypes()
                                                        }
                                                        val pDef = async {
                                                            try {
                                                                session.printers.list()
                                                            } catch (e: CancellationException) {
                                                                throw e
                                                            } catch (e: ApiException) {
                                                                if (e.isUnauthorized || e.isApiKeyOwnerDisabled || e.isEdgeAccessError) throw e
                                                                null
                                                            } catch (_: Exception) {
                                                                null
                                                            }
                                                        }
                                                        tDef.await() to pDef.await()
                                                    }
                                                }
                                                maintenanceTypes = fetchedTypes
                                                if (!fetchedPrinters.isNullOrEmpty()) {
                                                    printers = fetchedPrinters.sortedBy {
                                                        it.name.lowercase(Locale.US)
                                                    }
                                                }
                                                showAssignDialog = true
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Exception) {
                                                snackbarHostState.showSnackbar(
                                                    extrasErrorMessage(
                                                        e,
                                                        "Failed to load maintenance types.",
                                                    ),
                                                )
                                            } finally {
                                                isLoadingAssignData = false
                                            }
                                        }
                                    },
                                )
                            }
                        }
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
            if (printers.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedPrinterId == null,
                        onClick = { selectedPrinterId = null },
                        label = { Text(text = "All printers") },
                    )
                    for (printer in printers) {
                        FilterChip(
                            selected = selectedPrinterId == printer.id,
                            onClick = { selectedPrinterId = printer.id },
                            label = {
                                Text(
                                    text = printer.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = {
                    scope.launch {
                        loadOverview(
                            refreshing = true,
                            reset = false,
                            refreshPrinters = true,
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
                    LoadingState(message = "Loading maintenance...")
                }
                err != null && !hasLoaded -> {
                    PullRefreshPlaceholder {
                        ErrorState(
                            message = err,
                            onRetry = {
                                scope.launch { loadOverview(refreshing = false, reset = true) }
                            },
                            modifier = it,
                        )
                    }
                }
                counts.total == 0 -> {
                    PullRefreshPlaceholder {
                        EmptyState(
                            icon = Icons.Rounded.Build,
                            title = "No maintenance tasks",
                            subtitle = if (selectedPrinterId != null) {
                                "No maintenance tasks are assigned to this printer."
                            } else {
                                "Assigned maintenance schedules for your printers will appear here."
                            },
                            actionLabel = if (selectedPrinterId != null) "Show all printers" else null,
                            onAction = if (selectedPrinterId != null) {
                                { selectedPrinterId = null }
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
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item(key = "summary") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MetricTile(
                                    label = "Overdue",
                                    value = counts.overdue.toString(),
                                    icon = Icons.Rounded.WarningAmber,
                                    modifier = Modifier.weight(1f),
                                )
                                MetricTile(
                                    label = "Due soon",
                                    value = counts.dueSoon.toString(),
                                    icon = Icons.Rounded.Schedule,
                                    modifier = Modifier.weight(1f),
                                )
                                MetricTile(
                                    label = "OK",
                                    value = counts.ok.toString(),
                                    icon = Icons.Rounded.CheckCircleOutline,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }

                        item(key = "filters") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                for (filter in MaintenanceFilter.entries) {
                                    FilterChip(
                                        selected = selectedFilter == filter,
                                        onClick = { selectedFilter = filter },
                                        label = { Text(text = filter.label) },
                                    )
                                }
                            }
                        }

                        if (groups.isEmpty()) {
                            item(key = "filtered_empty") {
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
                                            text = "No maintenance tasks match this filter.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f),
                                        )
                                        if (selectedFilter != MaintenanceFilter.ALL) {
                                            TextButton(
                                                onClick = { selectedFilter = MaintenanceFilter.ALL },
                                            ) {
                                                Text(text = "Show all")
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            for (group in groups) {
                                val printerLabel = group.overview.printerName
                                val trailingText = listOfNotNull(
                                    group.overview.printerModel,
                                    group.overview.totalPrintHours
                                        .takeIf { it.isFinite() && it > 0.0 }
                                        ?.let { "${it.roundToInt()}h" },
                                ).joinToString(" · ")

                                item(key = "printer_${group.overview.printerId}") {
                                    SectionHeader(
                                        title = printerLabel,
                                        trailing = trailingText.takeIf { it.isNotEmpty() }?.let { meta ->
                                            {
                                                Text(
                                                    text = meta,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        },
                                    )
                                }

                                items(
                                    items = group.items,
                                    key = { "item_${it.id}" },
                                ) { item ->
                                    val matchedPrinter = printersById[item.printerId]
                                    val resolvedModel = item.printerModel
                                        ?: matchedPrinter?.model
                                        ?: group.overview.printerModel
                                    MaintenanceItemCard(
                                        item = item,
                                        printerName = item.printerName ?: printerLabel,
                                        onOpenHistory = { historyTarget = item to (item.printerName ?: printerLabel) },
                                        onComplete = {
                                            completeError = null
                                            completingItem = item to (item.printerName ?: printerLabel)
                                        },
                                        onSearchGuide = {
                                            val query = buildMaintenanceSearchQuery(
                                                taskName = item.maintenanceTypeName,
                                                printerModel = resolvedModel,
                                                printerProvider = matchedPrinter?.provider,
                                            )
                                            launchMaintenanceWebSearch(context, query) { msg ->
                                                scope.launch { snackbarHostState.showSnackbar(msg) }
                                            }
                                        },
                                        canEdit = canUpdate || canDelete,
                                        onEdit = { editingItem = item },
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

    if (showTypesDialog) {
        MaintenanceTypesDialog(
            session = session,
            canCreate = canCreate,
            canUpdate = canUpdate,
            canDelete = canDelete,
            onChanged = {
                scope.launch { loadOverview(refreshing = false, reset = false) }
            },
            onDismiss = { showTypesDialog = false },
        )
    }

    if (showAssignDialog) {
        AssignMaintenanceDialog(
            session = session,
            types = maintenanceTypes,
            printers = printers,
            initialPrinterId = selectedPrinterId,
            onAssigned = {
                showAssignDialog = false
                scope.launch {
                    loadOverview(refreshing = false, reset = false)
                    snackbarHostState.showSnackbar("Maintenance task assigned.")
                }
            },
            onDismiss = { showAssignDialog = false },
        )
    }

    val itemToEdit = editingItem
    if (itemToEdit != null) {
        EditMaintenanceItemDialog(
            session = session,
            item = itemToEdit,
            canDelete = canDelete,
            canUpdate = canUpdate,
            onChanged = {
                editingItem = null
                scope.launch {
                    loadOverview(refreshing = false, reset = false)
                    snackbarHostState.showSnackbar("Maintenance updated.")
                }
            },
            onDismiss = { editingItem = null },
        )
    }

    val pendingComplete = completingItem
    if (pendingComplete != null) {
        val (item, printerName) = pendingComplete
        CompleteMaintenanceDialog(
            item = item,
            printerName = printerName,
            isSubmitting = isCompleting,
            errorMessage = completeError,
            onDismiss = { if (!isCompleting) completingItem = null },
            onConfirm = { notes ->
                scope.launch {
                    isCompleting = true
                    completeError = null
                    try {
                        session.extras.completeMaintenanceItem(item.id, notes = notes)
                        isCompleting = false
                        completingItem = null
                        loadOverview(refreshing = false, reset = false)
                        snackbarHostState.showSnackbar("Marked as completed.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        isCompleting = false
                        completeError = extrasErrorMessage(e, "Failed to complete task.")
                    }
                }
            },
        )
    }

    val history = historyTarget
    if (history != null) {
        val (item, printerName) = history
        MaintenanceHistorySheet(
            session = session,
            item = item,
            printerName = printerName,
            onDismiss = { historyTarget = null },
        )
    }
}

private data class MaintenanceCounts(
    val overdue: Int,
    val dueSoon: Int,
    val ok: Int,
    val total: Int,
)

@Composable
private fun MaintenanceItemCard(
    item: MaintenanceItem,
    printerName: String,
    onOpenHistory: () -> Unit,
    onComplete: () -> Unit,
    onSearchGuide: (() -> Unit)? = null,
    canEdit: Boolean = false,
    onEdit: () -> Unit = {},
) {
    val colorScheme = MaterialTheme.colorScheme
    val (statusLabel, statusColor) = when {
        !item.enabled -> "Disabled" to colorScheme.outline
        item.severity == MaintenanceSeverity.DUE -> "Overdue" to colorScheme.error
        item.severity == MaintenanceSeverity.WARNING -> "Due soon" to colorScheme.tertiary
        else -> "OK" to colorScheme.primary
    }
    val subtitle = remember(printerName, item.interval, item.intervalHours) {
        if (item.intervalHours > 0.0) {
            "$printerName · Every ${formatIntervalSpan(item.interval, item.intervalHours)}"
        } else {
            printerName
        }
    }
    val remainingText = remember(item) { formatMaintenanceRemaining(item) }
    val usageText = remember(item) { formatMaintenanceUsage(item) }
    val lastDoneText = remember(item.lastPerformedAt) {
        formatUtcShortDate(item.lastPerformedAt)?.let { "Last done $it" } ?: "Never performed"
    }

    OutlinedCard(
        onClick = onOpenHistory,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (item.enabled) 1f else 0.7f),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.maintenanceTypeName.ifBlank { "Task #${item.maintenanceTypeId}" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StatusChip(label = statusLabel, color = statusColor)
                    if (onSearchGuide != null && item.maintenanceTypeName.isNotBlank()) {
                        IconButton(
                            onClick = onSearchGuide,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = "Search how to do this task",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (canEdit) {
                        IconButton(
                            onClick = onEdit,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit task",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            if (item.enabled && item.intervalHours > 0.0) {
                val fraction = item.progress.takeIf { it.isFinite() }?.toFloat()?.coerceIn(0f, 1f) ?: 0f
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = statusColor,
                        trackColor = colorScheme.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round,
                        drawStopIndicator = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = remainingText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (item.severity == MaintenanceSeverity.DUE) {
                                colorScheme.error
                            } else {
                                colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = usageText,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = lastDoneText,
                    style = MaterialTheme.typography.labelSmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onOpenHistory,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "History")
                }
                FilledTonalButton(
                    onClick = onComplete,
                    enabled = item.enabled,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "Complete")
                }
            }
        }
    }
}

@Composable
private fun CompleteMaintenanceDialog(
    item: MaintenanceItem,
    printerName: String,
    isSubmitting: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (notes: String?) -> Unit,
) {
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Complete task") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "${item.maintenanceTypeName.ifBlank { "Task #${item.maintenanceTypeId}" }} ($printerName)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(text = "Notes (optional)") },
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
                onClick = { onConfirm(notes.trim().takeIf { it.isNotEmpty() }) },
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(text = "Complete")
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
private fun MaintenanceHistorySheet(
    session: Session,
    item: MaintenanceItem,
    printerName: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    var entries by remember { mutableStateOf<List<MaintenanceHistoryEntry>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isUnavailable by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(session, item.id, reloadKey) {
        isLoading = true
        isUnavailable = false
        errorMessage = null
        try {
            entries = session.extras.getMaintenanceItemHistory(item.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isRouteAbsent) {
                isUnavailable = true
            } else {
                errorMessage = extrasErrorMessage(e, "Failed to load history.")
            }
        } catch (e: Exception) {
            errorMessage = extrasErrorMessage(e, "Failed to load history.")
        } finally {
            isLoading = false
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "History",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${item.maintenanceTypeName.ifBlank { "Task #${item.maintenanceTypeId}" }} · $printerName",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val err = errorMessage
            when {
                isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                isUnavailable -> {
                    Text(
                        text = "History is not available on this server.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                }
                err != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                        FilledTonalButton(onClick = { reloadKey += 1 }) {
                            Text(text = "Retry")
                        }
                    }
                }
                entries.isEmpty() -> {
                    Text(
                        text = "No completion history yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                    ) {
                        itemsIndexed(
                            items = entries,
                            key = { _, entry -> entry.id },
                        ) { index, entry ->
                            if (index > 0) HorizontalDivider()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val stamp = DateTimeUtils.parseUtcEpochMillis(entry.performedAt)
                                        ?.let { DateTimeUtils.formatShortDateTime(it, is24Hour = is24Hour) }
                                        ?: entry.performedAt
                                        ?: "Unknown date"
                                    Text(
                                        text = stamp,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (entry.hoursAtMaintenance.isFinite() && entry.hoursAtMaintenance > 0.0) {
                                        Text(
                                            text = "at ${formatCompactHours(entry.hoursAtMaintenance)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                val notes = entry.notes?.trim()
                                if (!notes.isNullOrEmpty()) {
                                    Text(
                                        text = notes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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

private fun formatCompactHours(hours: Double): String {
    val safe = if (hours.isFinite() && hours >= 0.0) hours else 0.0
    if (safe < 1.0) return "${(safe * 60.0).roundToInt()}m"
    return if (safe < 10.0) {
        String.format(Locale.US, "%.1fh", safe)
    } else {
        "${safe.roundToInt()}h"
    }
}

private fun allowsMaintenancePermission(
    session: Session,
    currentUser: CurrentUser?,
    permission: String,
): Boolean {
    val mode = session.profile.authMode
    if (mode == AuthMode.NONE || currentUser == null || !currentUser.permissionsKnown) return true
    return currentUser.can(permission, mode)
}

internal fun formatIntervalSpan(interval: MaintenanceInterval, value: Double): String {
    val safe = if (value.isFinite() && value > 0.0) value else 0.0
    val rounded = safe.roundToInt()
    return when (interval) {
        MaintenanceInterval.HOURS -> if (rounded == 1) "1 hour" else "$rounded hours"
        MaintenanceInterval.DAYS -> if (rounded == 1) "1 day" else "$rounded days"
    }
}

private fun formatDaySpan(days: Double): String? {
    if (!days.isFinite() || days < 1.0) return null
    val wholeDays = days.roundToInt().coerceAtLeast(1)
    if (wholeDays < 7) return if (wholeDays == 1) "1 day" else "$wholeDays days"
    if (wholeDays < 180) {
        val weeks = (days / 7.0).roundToInt().coerceAtLeast(1)
        return if (weeks == 1) "1 week" else "$weeks weeks"
    }
    val months = (days / 30.0).roundToInt().coerceAtLeast(1)
    return if (months == 1) "1 month" else "$months months"
}

private fun formatMaintenanceRemaining(item: MaintenanceItem): String {
    if (!item.enabled) return "Disabled"
    val left = abs(item.remaining.takeIf { it.isFinite() } ?: 0.0)
    val span = when (item.interval) {
        MaintenanceInterval.HOURS -> formatCompactHours(left)
        MaintenanceInterval.DAYS -> formatDaySpan(left)
    }
    if (span == null) {
        return if (item.isDue) "Overdue now" else "Due today"
    }
    return when {
        item.isDue -> "Overdue by $span"
        item.isWarning -> "Due in $span"
        else -> "$span left"
    }
}

private fun formatMaintenanceUsage(item: MaintenanceItem): String = when (item.interval) {
    MaintenanceInterval.HOURS -> {
        val done = item.hoursSinceMaintenance.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        "${formatCompactHours(done)} / ${item.intervalHours.roundToInt()}h"
    }
    MaintenanceInterval.DAYS -> {
        val done = item.daysSinceMaintenance?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        "${done.roundToInt()}d / ${item.intervalHours.roundToInt()}d"
    }
}

private val MAINTENANCE_WHITESPACE_RE = Regex("\\s+")

internal fun buildMaintenanceSearchQuery(
    taskName: String,
    printerModel: String?,
    printerProvider: PrinterProvider? = null,
): String {
    val model = printerModel?.trim()?.takeIf { it.isNotEmpty() }
    var cleaned = taskName.trim()
    if (model != null) {
        val suffix = "($model)"
        if (cleaned.endsWith(suffix, ignoreCase = true)) {
            cleaned = cleaned.dropLast(suffix.length).trim()
        }
    }
    cleaned = MAINTENANCE_WHITESPACE_RE.replace(cleaned.replace(':', ' '), " ").trim()
    if (cleaned.isEmpty()) return model?.let { "how to maintain $it" }.orEmpty()

    val qualifiedModel = if (model != null) {
        val lower = model.lowercase(Locale.US)
        when {
            printerProvider == PrinterProvider.BAMBU && "bambu" !in lower -> "Bambu Lab $model"
            (printerProvider == PrinterProvider.PRUSALINK || printerProvider == PrinterProvider.PRUSACONNECT) &&
                "prusa" !in lower -> "Prusa $model"
            printerProvider == PrinterProvider.ELEGOO_SDCP && "elegoo" !in lower -> "Elegoo $model"
            else -> model
        }
    } else {
        null
    }

    val prefix = if (cleaned.lowercase(Locale.US).startsWith("how to ")) "" else "how to "
    return when {
        qualifiedModel == null -> "$prefix$cleaned"
        cleaned.contains(qualifiedModel, ignoreCase = true) -> "$prefix$cleaned"
        else -> "$prefix$cleaned $qualifiedModel"
    }
}

private fun launchMaintenanceWebSearch(
    context: Context,
    query: String,
    onError: (String) -> Unit,
) {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return
    val intent = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, trimmed)
    runCatching {
        context.startActivity(intent)
    }.onFailure {
        onError("No browser or search app available.")
    }
}
