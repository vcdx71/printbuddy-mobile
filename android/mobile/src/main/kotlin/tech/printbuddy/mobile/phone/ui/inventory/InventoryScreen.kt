package tech.printbuddy.mobile.phone.ui.inventory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.AmsType
import tech.printbuddy.mobile.phone.data.model.EXTERNAL_HOLDER_UNIT
import tech.printbuddy.mobile.phone.data.model.FilamentSpool
import tech.printbuddy.mobile.phone.data.model.InventoryBackend
import tech.printbuddy.mobile.phone.data.model.LocalPreset
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.PrinterWithStatus
import tech.printbuddy.mobile.phone.data.model.SlotConfigOutcome
import tech.printbuddy.mobile.phone.data.model.SpoolAssignment
import tech.printbuddy.mobile.phone.data.model.SpoolmanStatus
import tech.printbuddy.mobile.phone.data.model.amsUnitName
import tech.printbuddy.mobile.phone.data.model.externalSlotIndex
import tech.printbuddy.mobile.phone.data.model.externalTrayId
import tech.printbuddy.mobile.phone.data.model.hasDualNozzle
import tech.printbuddy.mobile.phone.data.model.rackAmsOfModel
import tech.printbuddy.mobile.phone.data.model.rackExternalLabel
import tech.printbuddy.mobile.phone.data.model.rackSlotCount
import tech.printbuddy.mobile.phone.data.model.unitAmsType
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.WsEvent
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.FilamentSwatch
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.SearchField
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import java.util.Locale
import kotlin.math.roundToInt

private const val TAB_SPOOLS = 0
private const val TAB_PRESETS = 1

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(
    session: Session,
    currentUser: CurrentUser?,
    onOpenDrawer: () -> Unit,
    onOpenOfdBrowser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val authMode = session.profile.authMode
    val canEdit = remember(currentUser, authMode) {
        authMode == AuthMode.NONE || (currentUser?.can(Permissions.INVENTORY_UPDATE, authMode) ?: true)
    }

    var selectedTab by remember(session) { mutableIntStateOf(TAB_SPOOLS) }

    var backend by remember(session) { mutableStateOf(InventoryBackend.LOCAL) }
    var spoolmanStatus by remember(session) { mutableStateOf<SpoolmanStatus?>(null) }
    var spools by remember(session) { mutableStateOf<List<FilamentSpool>>(emptyList()) }
    var assignments by remember(session) { mutableStateOf<List<SpoolAssignment>>(emptyList()) }
    var printers by remember(session) { mutableStateOf<List<PrinterWithStatus>>(emptyList()) }
    var hasLoadedSpools by remember(session) { mutableStateOf(false) }
    var loadingSpools by remember(session) { mutableStateOf(true) }
    var refreshingSpools by remember(session) { mutableStateOf(false) }
    var spoolsError by remember(session) { mutableStateOf<String?>(null) }
    var searchQuery by remember(session) { mutableStateOf("") }
    var selectedMaterial by remember(session) { mutableStateOf<String?>(null) }

    var presets by remember(session) { mutableStateOf<List<LocalPreset>>(emptyList()) }
    var hasLoadedPresets by remember(session) { mutableStateOf(false) }
    var loadingPresets by remember(session) { mutableStateOf(false) }
    var refreshingPresets by remember(session) { mutableStateOf(false) }
    var presetsError by remember(session) { mutableStateOf<String?>(null) }
    var presetQuery by remember(session) { mutableStateOf("") }

    var showCreateSheet by remember { mutableStateOf(false) }
    var editingSpool by remember { mutableStateOf<FilamentSpool?>(null) }
    var savingSpool by remember { mutableStateOf(false) }
    var sheetError by remember { mutableStateOf<String?>(null) }
    var assignTarget by remember { mutableStateOf<FilamentSpool?>(null) }
    var assigning by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<FilamentSpool?>(null) }
    var busySpoolId by remember { mutableStateOf<Int?>(null) }

    val wsStatuses by session.ws.statuses.collectAsState()

    fun showSnack(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    suspend fun loadSpools(forceBackend: Boolean = false, silent: Boolean = false) {
        if (!silent) {
            if (hasLoadedSpools) {
                refreshingSpools = true
            } else {
                loadingSpools = true
            }
            spoolsError = null
        }
        try {
            val detected = session.inventory.detectBackend(forceRefresh = forceBackend)
            val result = coroutineScope {
                val statusDeferred = async {
                    if (detected == InventoryBackend.SPOOLMAN) {
                        try {
                            session.inventory.getSpoolmanStatus()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    } else {
                        null
                    }
                }
                val spoolsDeferred = async {
                    session.inventory.listSpools(includeArchived = false, backend = detected)
                }
                val assignmentsDeferred = async {
                    try {
                        session.inventory.listAssignments(backend = detected)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: ApiException) {
                        emptyList()
                    }
                }
                val printersDeferred = async {
                    try {
                        session.printers.listWithStatus()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        printers
                    }
                }
                InventorySnapshot(
                    backend = detected,
                    spoolmanStatus = statusDeferred.await(),
                    spools = spoolsDeferred.await(),
                    assignments = assignmentsDeferred.await(),
                    printers = printersDeferred.await(),
                )
            }
            backend = result.backend
            spoolmanStatus = result.spoolmanStatus
            spools = result.spools
            assignments = result.assignments
            printers = result.printers
            hasLoadedSpools = true
            spoolsError = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!silent) {
                val msg = formatInventoryError(e, "Could not load filament inventory.")
                if (hasLoadedSpools) {
                    showSnack(msg)
                } else {
                    spoolsError = msg
                }
            }
        } finally {
            if (!silent) {
                loadingSpools = false
                refreshingSpools = false
            }
        }
    }

    suspend fun loadPresets(isRefresh: Boolean = false) {
        if (isRefresh && hasLoadedPresets) {
            refreshingPresets = true
        } else {
            loadingPresets = true
        }
        presetsError = null
        try {
            presets = session.inventory.listLocalPresets()
            hasLoadedPresets = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isRouteAbsent) {
                presets = emptyList()
                hasLoadedPresets = true
                presetsError = null
            } else {
                val msg = formatInventoryError(e, "Could not load local presets.")
                if (hasLoadedPresets) showSnack(msg) else presetsError = msg
            }
        } catch (e: Exception) {
            val msg = formatInventoryError(e, "Could not load local presets.")
            if (hasLoadedPresets) showSnack(msg) else presetsError = msg
        } finally {
            loadingPresets = false
            refreshingPresets = false
        }
    }

    LaunchedEffect(session) {
        loadSpools(forceBackend = true)
    }

    LaunchedEffect(session) {
        var debounceJob: Job? = null
        session.ws.events.collect { event ->
            if (event is WsEvent.InventoryChanged) {
                debounceJob?.cancel()
                debounceJob = launch {
                    delay(600L)
                    if (!loadingSpools && !refreshingSpools) {
                        loadSpools(forceBackend = false, silent = true)
                    }
                }
            }
        }
    }

    LaunchedEffect(session, selectedTab) {
        if (selectedTab == TAB_PRESETS && !hasLoadedPresets && !loadingPresets) {
            loadPresets()
        }
    }

    val materials = remember(spools) {
        spools.map { it.material.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { it.uppercase(Locale.US) }
            .sortedBy { it.lowercase(Locale.US) }
    }

    LaunchedEffect(materials) {
        val current = selectedMaterial
        if (current != null && materials.none { it.equals(current, ignoreCase = true) }) {
            selectedMaterial = null
        }
    }

    val assignmentsBySpool = remember(assignments) {
        assignments.groupBy { it.spoolId }
    }
    val printerNameById = remember(printers) {
        printers.associate { it.printer.id to it.printer.name }
    }

    val filteredSpools = remember(spools, searchQuery, selectedMaterial) {
        val q = searchQuery.trim().lowercase(Locale.US)
        val mat = selectedMaterial
        spools.filter { spool ->
            val matOk = mat == null || spool.material.equals(mat, ignoreCase = true)
            if (!matOk) return@filter false
            if (q.isEmpty()) return@filter true
            spool.material.lowercase(Locale.US).contains(q) ||
                spool.subtype?.lowercase(Locale.US)?.contains(q) == true ||
                spool.brand?.lowercase(Locale.US)?.contains(q) == true ||
                spool.colorName?.lowercase(Locale.US)?.contains(q) == true ||
                spool.storageLocation?.lowercase(Locale.US)?.contains(q) == true ||
                spool.materialNumber?.lowercase(Locale.US)?.contains(q) == true ||
                spool.note?.lowercase(Locale.US)?.contains(q) == true
        }
    }

    val filteredPresets = remember(presets, presetQuery) {
        val q = presetQuery.trim().lowercase(Locale.US)
        if (q.isEmpty()) {
            presets
        } else {
            presets.filter { preset ->
                preset.name.lowercase(Locale.US).contains(q) ||
                    preset.filamentType?.lowercase(Locale.US)?.contains(q) == true ||
                    preset.compatiblePrinters?.any { it.lowercase(Locale.US).contains(q) } == true
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Filaments") },
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = "Open navigation menu",
                        )
                    }
                },
                actions = {
                    TextButton(onClick = onOpenOfdBrowser) {
                        Icon(
                            imageVector = Icons.Rounded.AutoStories,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Catalog")
                    }
                    IconButton(
                        onClick = {
                            scope.launch {
                                if (selectedTab == TAB_SPOOLS) {
                                    loadSpools(forceBackend = true)
                                } else {
                                    loadPresets(isRefresh = true)
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            if (selectedTab == TAB_SPOOLS && canEdit) {
                ExtendedFloatingActionButton(
                    onClick = {
                        sheetError = null
                        showCreateSheet = true
                    },
                    icon = { Icon(imageVector = Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Add spool") },
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == TAB_SPOOLS,
                    onClick = { selectedTab = TAB_SPOOLS },
                    text = { Text("Spools") },
                )
                Tab(
                    selected = selectedTab == TAB_PRESETS,
                    onClick = { selectedTab = TAB_PRESETS },
                    text = { Text("Presets") },
                )
            }

            if (selectedTab == TAB_SPOOLS) {
                SpoolsTabContent(
                    backend = backend,
                    spoolmanStatus = spoolmanStatus,
                    spools = spools,
                    filteredSpools = filteredSpools,
                    materials = materials,
                    selectedMaterial = selectedMaterial,
                    searchQuery = searchQuery,
                    loading = loadingSpools,
                    refreshing = refreshingSpools,
                    error = spoolsError,
                    canEdit = canEdit,
                    busySpoolId = busySpoolId,
                    assignmentsBySpool = assignmentsBySpool,
                    printerNameById = printerNameById,
                    onSearchChange = { searchQuery = it },
                    onSelectMaterial = { selectedMaterial = it },
                    onClearFilters = {
                        searchQuery = ""
                        selectedMaterial = null
                    },
                    onRefresh = { scope.launch { loadSpools(forceBackend = true) } },
                    onOpenOfdBrowser = onOpenOfdBrowser,
                    onEditSpool = { spool ->
                        sheetError = null
                        editingSpool = spool
                    },
                    onAssignSpool = { spool -> assignTarget = spool },
                    onUnassignSpool = { spool, assignment ->
                        scope.launch {
                            busySpoolId = spool.id
                            try {
                                session.inventory.unassignSlot(
                                    printerId = assignment.printerId,
                                    amsId = assignment.amsId,
                                    trayId = assignment.trayId,
                                    spoolId = spool.id,
                                    backend = backend,
                                )
                                showSnack("Spool unassigned.")
                                loadSpools(silent = true)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                showSnack(formatInventoryError(e, "Could not unassign spool."))
                            } finally {
                                busySpoolId = null
                            }
                        }
                    },
                    onDeleteSpool = { spool -> deleteTarget = spool },
                )
            } else {
                PresetsTabContent(
                    presets = presets,
                    filteredPresets = filteredPresets,
                    query = presetQuery,
                    loading = loadingPresets,
                    refreshing = refreshingPresets,
                    error = presetsError,
                    onQueryChange = { presetQuery = it },
                    onRefresh = { scope.launch { loadPresets(isRefresh = true) } },
                )
            }
        }
    }

    val activeEdit = editingSpool
    if (showCreateSheet || activeEdit != null) {
        SpoolEditSheet(
            initialSpool = activeEdit,
            backend = backend,
            saving = savingSpool,
            errorMessage = sheetError,
            onDismiss = {
                if (!savingSpool) {
                    showCreateSheet = false
                    editingSpool = null
                    sheetError = null
                }
            },
            onOpenOfdBrowser = if (activeEdit == null) onOpenOfdBrowser else null,
            onSave = { request ->
                scope.launch {
                    savingSpool = true
                    sheetError = null
                    try {
                        if (activeEdit == null) {
                            session.inventory.createSpool(request, backend = backend)
                            showCreateSheet = false
                            showSnack("Spool added.")
                        } else {
                            session.inventory.updateSpool(activeEdit.id, request, backend = backend)
                            editingSpool = null
                            showSnack("Spool updated.")
                        }
                        loadSpools(silent = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        sheetError = formatInventoryError(
                            e,
                            if (activeEdit == null) "Could not add spool." else "Could not update spool.",
                        )
                    } finally {
                        savingSpool = false
                    }
                }
            },
        )
    }

    val toAssign = assignTarget
    if (toAssign != null) {
        val currentAssignment = assignmentsBySpool[toAssign.id]?.firstOrNull()
        AssignSpoolDialog(
            spool = toAssign,
            printers = printers,
            liveStatuses = wsStatuses,
            currentAssignment = currentAssignment,
            submitting = assigning,
            onDismiss = { if (!assigning) assignTarget = null },
            onConfirm = { printerId, amsId, trayId, slotLabel ->
                scope.launch {
                    assigning = true
                    try {
                        val outcome = session.inventory.assignSpoolToSlot(
                            spoolId = toAssign.id,
                            printerId = printerId,
                            amsId = amsId,
                            trayId = trayId,
                            move = currentAssignment != null,
                            backend = backend,
                        )
                        val printerLabel = printerNameById[printerId] ?: "Printer #$printerId"
                        val msg = when (outcome) {
                            SlotConfigOutcome.CONFIGURED -> "Assigned to $printerLabel · $slotLabel."
                            SlotConfigOutcome.WAITS_FOR_SPOOL ->
                                "Assigned to $printerLabel · $slotLabel (waiting for spool)."
                            SlotConfigOutcome.WAITS_FOR_PRINTER ->
                                "Assigned to $printerLabel · $slotLabel (pending printer online)."
                        }
                        assignTarget = null
                        showSnack(msg)
                        loadSpools(silent = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showSnack(formatInventoryError(e, "Could not assign spool to slot."))
                    } finally {
                        assigning = false
                    }
                }
            },
        )
    }

    val toDelete = deleteTarget
    if (toDelete != null) {
        val label = spoolDisplayTitle(toDelete)
        ConfirmDialog(
            title = "Delete spool?",
            body = "Remove $label from your inventory? This cannot be undone.",
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { deleteTarget = null },
            onConfirm = {
                deleteTarget = null
                scope.launch {
                    busySpoolId = toDelete.id
                    try {
                        session.inventory.deleteSpool(toDelete.id, backend = backend)
                        showSnack("Spool deleted.")
                        loadSpools(silent = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showSnack(formatInventoryError(e, "Could not delete spool."))
                    } finally {
                        busySpoolId = null
                    }
                }
            },
        )
    }
}

private data class InventorySnapshot(
    val backend: InventoryBackend,
    val spoolmanStatus: SpoolmanStatus?,
    val spools: List<FilamentSpool>,
    val assignments: List<SpoolAssignment>,
    val printers: List<PrinterWithStatus>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpoolsTabContent(
    backend: InventoryBackend,
    spoolmanStatus: SpoolmanStatus?,
    spools: List<FilamentSpool>,
    filteredSpools: List<FilamentSpool>,
    materials: List<String>,
    selectedMaterial: String?,
    searchQuery: String,
    loading: Boolean,
    refreshing: Boolean,
    error: String?,
    canEdit: Boolean,
    busySpoolId: Int?,
    assignmentsBySpool: Map<Int, List<SpoolAssignment>>,
    printerNameById: Map<Int, String>,
    onSearchChange: (String) -> Unit,
    onSelectMaterial: (String?) -> Unit,
    onClearFilters: () -> Unit,
    onRefresh: () -> Unit,
    onOpenOfdBrowser: () -> Unit,
    onEditSpool: (FilamentSpool) -> Unit,
    onAssignSpool: (FilamentSpool) -> Unit,
    onUnassignSpool: (FilamentSpool, SpoolAssignment) -> Unit,
    onDeleteSpool: (FilamentSpool) -> Unit,
) {
    when {
        loading && spools.isEmpty() -> LoadingState(message = "Loading filaments…")
        error != null && spools.isEmpty() -> ErrorState(message = error, onRetry = onRefresh)
        else -> {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SearchField(
                        query = searchQuery,
                        onQueryChange = onSearchChange,
                        placeholder = "Search spools…",
                        modifier = Modifier.weight(1f),
                    )
                }

                if (backend == InventoryBackend.SPOOLMAN || materials.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                    ) {
                        if (backend == InventoryBackend.SPOOLMAN) {
                            item(key = "spoolman_badge") {
                                val offline = spoolmanStatus?.connected == false
                                StatusChip(
                                    label = if (offline) "Spoolman · Offline" else "Spoolman",
                                    color = if (offline) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                )
                            }
                        }
                        if (materials.isNotEmpty()) {
                            item(key = "mat_all") {
                                FilterChip(
                                    selected = selectedMaterial == null,
                                    onClick = { onSelectMaterial(null) },
                                    label = { Text("All (${spools.size})") },
                                )
                            }
                            items(materials, key = { "mat_$it" }) { mat ->
                                FilterChip(
                                    selected = selectedMaterial?.equals(mat, ignoreCase = true) == true,
                                    onClick = {
                                        onSelectMaterial(
                                            if (selectedMaterial?.equals(mat, ignoreCase = true) == true) {
                                                null
                                            } else {
                                                mat
                                            },
                                        )
                                    },
                                    label = { Text(mat) },
                                )
                            }
                        }
                    }
                }

                PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when {
                        spools.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                EmptyState(
                                    icon = Icons.Rounded.Inventory2,
                                    title = "No filament spools",
                                    subtitle = "Add a spool manually or pick one from the Open Filament Database.",
                                    actionLabel = "Browse OFD catalog",
                                    onAction = onOpenOfdBrowser,
                                    modifier = Modifier.padding(top = 48.dp, bottom = 96.dp),
                                )
                            }
                        }
                        filteredSpools.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                EmptyState(
                                    icon = Icons.Rounded.SearchOff,
                                    title = "No matching spools",
                                    subtitle = "Try clearing your search or material filter.",
                                    actionLabel = "Clear filters",
                                    onAction = onClearFilters,
                                    modifier = Modifier.padding(top = 48.dp, bottom = 96.dp),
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
                                    bottom = 96.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(filteredSpools, key = { it.id }) { spool ->
                                    SpoolCard(
                                        spool = spool,
                                        assignments = assignmentsBySpool[spool.id].orEmpty(),
                                        printerNameById = printerNameById,
                                        canEdit = canEdit,
                                        busy = busySpoolId == spool.id,
                                        onEdit = { onEditSpool(spool) },
                                        onAssign = { onAssignSpool(spool) },
                                        onUnassign = { assignment -> onUnassignSpool(spool, assignment) },
                                        onDelete = { onDeleteSpool(spool) },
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

@Composable
internal fun SpoolCard(
    spool: FilamentSpool,
    assignments: List<SpoolAssignment>,
    printerNameById: Map<Int, String>,
    canEdit: Boolean,
    busy: Boolean,
    onEdit: () -> Unit,
    onAssign: () -> Unit,
    onUnassign: (SpoolAssignment) -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val lowStock = spool.isLowStock()
    val primaryAssignment = assignments.firstOrNull()

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = canEdit && !busy, onClick = onEdit),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.Top,
        ) {
            FilamentSwatch(
                hex = spool.rgba,
                size = 38.dp,
                modifier = Modifier.padding(top = 2.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = spoolDisplayTitle(spool),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (spool.colorName != null || lowStock || spool.isArchived) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        spool.colorName?.let { colorLine ->
                            Text(
                                text = colorLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                        if (lowStock) {
                            InventoryBadgePill(
                                text = "Low stock",
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                        if (spool.isArchived) {
                            InventoryBadgePill(
                                text = "Archived",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (assignments.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(assignments, key = { "${it.printerId}_${it.amsId}_${it.trayId}" }) { a ->
                            val printerName = a.printerName
                                ?: printerNameById[a.printerId]
                                ?: "Printer #${a.printerId}"
                            InventoryBadgePill(
                                text = "$printerName · ${formatAssignmentSlotLabel(a)}",
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }

                val metaParts = buildList {
                    spool.storageLocation?.let { add(it) }
                    spool.materialNumber?.let { add("Lot $it") }
                }
                if (metaParts.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (spool.storageLocation != null) {
                            Icon(
                                imageVector = Icons.Rounded.Place,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (spool.labelWeight > 0) {
                    val remInt = spool.remainingWeight.roundToInt()
                    val pctInt = spool.remainingPercent.roundToInt().coerceIn(0, 100)
                    val fraction = (spool.remainingPercent / 100.0).toFloat().coerceIn(0f, 1f)
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "$remInt / ${spool.labelWeight} g",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "$pctInt%",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (lowStock) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = if (lowStock) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                    )
                } else if (spool.weightUsed > 0.0) {
                    Text(
                        text = "${spool.weightUsed.roundToInt()} g used",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(12.dp)
                        .size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else if (canEdit) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Spool actions",
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(if (primaryAssignment != null) "Move to slot" else "Assign to slot")
                            },
                            leadingIcon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onAssign()
                            },
                        )
                        if (primaryAssignment != null) {
                            DropdownMenuItem(
                                text = { Text("Unassign") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.LinkOff, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onUnassign(primaryAssignment)
                                },
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            },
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
            } else {
                Spacer(modifier = Modifier.width(8.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PresetsTabContent(
    presets: List<LocalPreset>,
    filteredPresets: List<LocalPreset>,
    query: String,
    loading: Boolean,
    refreshing: Boolean,
    error: String?,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
) {
    when {
        loading && presets.isEmpty() -> LoadingState(message = "Loading presets…")
        error != null && presets.isEmpty() -> ErrorState(message = error, onRetry = onRefresh)
        else -> {
            Column(modifier = Modifier.fillMaxSize()) {
                SearchField(
                    query = query,
                    onQueryChange = onQueryChange,
                    placeholder = "Search presets…",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
                PullToRefreshBox(
                    isRefreshing = refreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (filteredPresets.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                        ) {
                            EmptyState(
                                icon = Icons.Rounded.Tune,
                                title = if (presets.isEmpty()) "No local presets" else "No matching presets",
                                subtitle = if (presets.isEmpty()) {
                                    "Local filament slicer presets configured on Printbuddy appear here."
                                } else {
                                    "Try a different search term."
                                },
                                modifier = Modifier.padding(top = 48.dp, bottom = 48.dp),
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(filteredPresets, key = { it.id }) { preset ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Text(
                                            text = preset.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val tempRange = formatTempRange(
                                            preset.nozzleTempMin,
                                            preset.nozzleTempMax,
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            preset.filamentType?.let { type ->
                                                InventoryBadgePill(
                                                    text = type,
                                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                                )
                                            }
                                            if (tempRange != null) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Thermostat,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                    Text(
                                                        text = tempRange,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                        val compat = preset.compatiblePrinters
                                        if (!compat.isNullOrEmpty()) {
                                            Text(
                                                text = compat.joinToString(", "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                            item(key = "presets_spacer") { Spacer(modifier = Modifier.height(16.dp)) }
                        }
                    }
                }
            }
        }
    }
}

private data class SlotChoice(
    val amsId: Int,
    val trayId: Int,
    val label: String,
    val occupiedColor: String? = null,
    val occupiedMaterial: String? = null,
)

@Composable
private fun AssignSpoolDialog(
    spool: FilamentSpool,
    printers: List<PrinterWithStatus>,
    liveStatuses: Map<Int, PrinterStatus>,
    currentAssignment: SpoolAssignment?,
    submitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (printerId: Int, amsId: Int, trayId: Int, slotLabel: String) -> Unit,
) {
    if (printers.isEmpty()) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Assign to slot") },
            text = { Text("No printers are configured on this server.") },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text("Close") }
            },
        )
        return
    }

    var selectedPrinterId by remember(spool.id) {
        val initial = currentAssignment?.printerId
            ?.takeIf { id -> printers.any { it.printer.id == id } }
            ?: printers.first().printer.id
        mutableIntStateOf(initial)
    }
    var useExternal by remember(spool.id) {
        mutableStateOf(currentAssignment?.isExternalSpool == true)
    }
    var selectedAmsId by remember(spool.id) {
        mutableIntStateOf(
            if (currentAssignment != null && !currentAssignment.isExternalSpool) {
                currentAssignment.amsId
            } else {
                0
            },
        )
    }
    var selectedTrayId by remember(spool.id) {
        mutableIntStateOf(currentAssignment?.trayId ?: 0)
    }

    val selectedEntry = printers.firstOrNull { it.printer.id == selectedPrinterId } ?: printers.first()
    val effectiveStatus = liveStatuses[selectedEntry.printer.id] ?: selectedEntry.status

    val amsChoices = remember(selectedEntry.printer.id, effectiveStatus) {
        buildAmsSlotChoices(effectiveStatus)
    }
    val externalChoices = remember(selectedEntry.printer.id, selectedEntry.printer.model, selectedEntry.printer.nozzleCount) {
        buildExternalSlotChoices(selectedEntry.printer.model, selectedEntry.printer.nozzleCount)
    }

    LaunchedEffect(selectedPrinterId, useExternal, amsChoices, externalChoices) {
        if (useExternal) {
            if (externalChoices.none { it.trayId == selectedTrayId }) {
                selectedTrayId = externalChoices.firstOrNull()?.trayId ?: 0
            }
        } else if (amsChoices.isNotEmpty()) {
            if (amsChoices.none { it.amsId == selectedAmsId && it.trayId == selectedTrayId }) {
                val first = amsChoices.first()
                selectedAmsId = first.amsId
                selectedTrayId = first.trayId
            }
        } else {
            if (selectedAmsId !in 0..3) selectedAmsId = 0
            if (selectedTrayId !in 0..3) selectedTrayId = 0
        }
    }

    val chosenSlotLabel = if (useExternal) {
        externalChoices.firstOrNull { it.trayId == selectedTrayId }?.label ?: "External spool"
    } else if (amsChoices.isNotEmpty()) {
        amsChoices.firstOrNull { it.amsId == selectedAmsId && it.trayId == selectedTrayId }?.label
            ?: "${amsUnitName(selectedAmsId)} · ${selectedTrayId + 1}"
    } else {
        "${amsUnitName(selectedAmsId)} · ${selectedTrayId + 1}"
    }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = {
            Column {
                Text("Assign to slot")
                Text(
                    text = spoolDisplayTitle(spool),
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
                Text(
                    text = "Printer",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    printers.forEach { entry ->
                        val p = entry.printer
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = !submitting) { selectedPrinterId = p.id }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selectedPrinterId == p.id,
                                onClick = { if (!submitting) selectedPrinterId = p.id },
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = p.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                p.model?.let { model ->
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

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !useExternal,
                        onClick = { if (!submitting) useExternal = false },
                        label = { Text("AMS") },
                    )
                    FilterChip(
                        selected = useExternal,
                        onClick = { if (!submitting) useExternal = true },
                        label = { Text("External spool") },
                    )
                }

                if (useExternal) {
                    if (externalChoices.size == 1) {
                        Text(
                            text = "Assigns to the printer's external spool holder.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(externalChoices, key = { it.trayId }) { choice ->
                                FilterChip(
                                    selected = selectedTrayId == choice.trayId,
                                    onClick = { if (!submitting) selectedTrayId = choice.trayId },
                                    label = { Text(choice.label) },
                                )
                            }
                        }
                    }
                } else if (amsChoices.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        amsChoices.forEach { choice ->
                            val isSelected = selectedAmsId == choice.amsId &&
                                selectedTrayId == choice.trayId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = !submitting) {
                                        selectedAmsId = choice.amsId
                                        selectedTrayId = choice.trayId
                                    }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = {
                                        if (!submitting) {
                                            selectedAmsId = choice.amsId
                                            selectedTrayId = choice.trayId
                                        }
                                    },
                                )
                                Text(
                                    text = choice.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                if (choice.occupiedMaterial != null || choice.occupiedColor != null) {
                                    FilamentSwatch(hex = choice.occupiedColor, size = 14.dp)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = choice.occupiedMaterial ?: "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Unit",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items((0..3).toList(), key = { it }) { unitIdx ->
                            FilterChip(
                                selected = selectedAmsId == unitIdx,
                                onClick = { if (!submitting) selectedAmsId = unitIdx },
                                label = { Text(amsUnitName(unitIdx)) },
                            )
                        }
                    }
                    Text(
                        text = "Slot",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (trayIdx in 0..3) {
                            FilterChip(
                                selected = selectedTrayId == trayIdx,
                                onClick = { if (!submitting) selectedTrayId = trayIdx },
                                label = { Text("${trayIdx + 1}") },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !submitting,
                onClick = {
                    val targetAms = if (useExternal) EXTERNAL_HOLDER_UNIT else selectedAmsId
                    onConfirm(selectedPrinterId, targetAms, selectedTrayId, chosenSlotLabel)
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
                Text("Assign")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !submitting) {
                Text("Cancel")
            }
        },
    )
}

private fun buildAmsSlotChoices(status: PrinterStatus?): List<SlotChoice> {
    if (status == null || status.ams.isEmpty()) return emptyList()
    val out = ArrayList<SlotChoice>()
    status.ams.forEachIndexed { uIndex, unit ->
        val amsId = unit.id ?: uIndex
        val resolvedType = unitAmsType(amsId, unit.amsType)
        val isHt = unit.isAmsHt == true || resolvedType == AmsType.N3S || unit.trays.size == 1
        val unitName = unit.nameAt(uIndex)
        if (unit.trays.isEmpty()) {
            if (isHt) {
                out.add(SlotChoice(amsId, 0, unitName))
            } else {
                for (t in 0..3) {
                    out.add(SlotChoice(amsId, t, "$unitName · ${t + 1}"))
                }
            }
        } else {
            val trayIds = unit.trays.map { it.id }
            val distinctIds = trayIds.toSet()
            val usableIds = null !in distinctIds && distinctIds.size == trayIds.size
            unit.trays.forEachIndexed { tIndex, tray ->
                val trayId = if (usableIds) tray.id ?: tIndex else tIndex
                val label = if (isHt) unitName else "$unitName · ${trayId + 1}"
                out.add(
                    SlotChoice(
                        amsId = amsId,
                        trayId = trayId,
                        label = label,
                        occupiedColor = tray.trayColor,
                        occupiedMaterial = tray.materialLabel,
                    ),
                )
            }
        }
    }
    return out
}

private fun buildExternalSlotChoices(model: String?, nozzleCount: Int?): List<SlotChoice> {
    val rackType = rackAmsOfModel(model)
    if (rackType != null) {
        val count = rackSlotCount(rackType).coerceAtLeast(1)
        return (1..count).map { n ->
            val global = 256 - n
            SlotChoice(
                amsId = EXTERNAL_HOLDER_UNIT,
                trayId = externalSlotIndex(global),
                label = rackExternalLabel(global),
            )
        }
    }
    if (hasDualNozzle(model) || (nozzleCount ?: 1) >= 2) {
        return listOf(
            SlotChoice(EXTERNAL_HOLDER_UNIT, 0, "Ext-L"),
            SlotChoice(EXTERNAL_HOLDER_UNIT, 1, "Ext-R"),
        )
    }
    return listOf(SlotChoice(EXTERNAL_HOLDER_UNIT, 0, "External spool"))
}

internal fun spoolDisplayTitle(spool: FilamentSpool): String =
    listOfNotNull(
        spool.brand?.trim()?.takeIf { it.isNotEmpty() },
        spool.material.trim().takeIf { it.isNotEmpty() },
        spool.subtype?.trim()?.takeIf { it.isNotEmpty() },
    ).joinToString(" ").ifEmpty { spool.material }

internal fun formatAssignmentSlotLabel(assignment: SpoolAssignment): String {
    if (!assignment.isExternalSpool) return assignment.slotLabel
    if (assignment.isRackExternal) return rackExternalLabel(externalTrayId(assignment.trayId))
    if (hasDualNozzle(assignment.printerModel)) {
        return when (assignment.extruder) {
            1 -> "Ext-L"
            0 -> "Ext-R"
            else -> "External"
        }
    }
    return if (assignment.trayId == 1) "Ext-R" else "External"
}

internal fun formatTempRange(min: Int?, max: Int?): String? = when {
    min != null && max != null -> "$min–$max °C"
    min != null -> "$min °C+"
    max != null -> "≤$max °C"
    else -> null
}
