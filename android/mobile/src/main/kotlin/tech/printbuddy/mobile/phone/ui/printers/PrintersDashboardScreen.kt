package tech.printbuddy.mobile.phone.ui.printers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.ImageLoader
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.AmsType
import tech.printbuddy.mobile.phone.data.model.FirmwareUpdateInfo
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterHaSelectState
import tech.printbuddy.mobile.phone.data.model.PrinterHaSensorReading
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.SmartPlug
import tech.printbuddy.mobile.phone.data.model.SmartPlugReading
import tech.printbuddy.mobile.phone.data.model.SmartPlugStatus
import tech.printbuddy.mobile.phone.data.model.formatSlotLabel
import tech.printbuddy.mobile.phone.data.model.hmsLabel
import tech.printbuddy.mobile.phone.data.model.isRackPrinterModel
import tech.printbuddy.mobile.phone.data.model.unitAmsType
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.WsConnectionState
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.AmsTrayPill
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.StatusChip

private sealed interface EditSheetTarget {
    data object Create : EditSheetTarget
    data class Edit(val printer: Printer) : EditSheetTarget
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrintersDashboardScreen(
    session: Session,
    currentUser: CurrentUser?,
    onOpenDrawer: () -> Unit,
    onOpenPrinter: (Int) -> Unit,
    onOpenCamera: (Int, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val authMode = session.profile.authMode
    val canAdd = canAddPrinter(currentUser, authMode)
    val canEdit = canEditPrinter(currentUser, authMode)
    val canCamera = canViewCamera(currentUser, authMode)
    val canClear = canClearPlate(currentUser, authMode)
    val canReadHa = hasPermission(currentUser, authMode, Permissions.SMART_PLUGS_READ)
    val canControlHa = hasPermission(currentUser, authMode, Permissions.SMART_PLUGS_CONTROL)
    val canReadFirmware = hasPermission(currentUser, authMode, Permissions.FIRMWARE_READ)
    val isApiKey = authMode == AuthMode.API_KEY
    val is24Hour = rememberIs24Hour()
    val lifecycleOwner = LocalLifecycleOwner.current

    val wsStatuses by session.ws.statuses.collectAsState()
    val wsState by session.ws.connectionState.collectAsState()

    var printers by remember(session.api) { mutableStateOf<List<Printer>>(emptyList()) }
    var plugReadings by remember(session.api) { mutableStateOf<Map<Int, SmartPlugReading>>(emptyMap()) }
    var imageRevision by remember(session.api) { mutableIntStateOf(0) }
    var initialLoading by remember(session.api) { mutableStateOf(true) }
    var isRefreshing by remember(session.api) { mutableStateOf(false) }
    var errorMessage by remember(session.api) { mutableStateOf<String?>(null) }
    var editTarget by remember(session.api) { mutableStateOf<EditSheetTarget?>(null) }
    var pendingPlugToggle by remember(session.api) { mutableStateOf<Pair<Printer, SmartPlugReading>?>(null) }
    var clearingPrinterIds by remember(session.api) { mutableStateOf<Set<Int>>(emptySet()) }
    var togglingPlugIds by remember(session.api) { mutableStateOf<Set<Int>>(emptySet()) }
    var haSensorsByPrinter by remember(session.api) {
        mutableStateOf<Map<Int, List<PrinterHaSensorReading>>>(emptyMap())
    }
    var haSelectsByPrinter by remember(session.api) {
        mutableStateOf<Map<Int, List<PrinterHaSelectState>>>(emptyMap())
    }
    var pendingHaSelectIds by remember(session.api) { mutableStateOf<Set<Int>>(emptySet()) }
    val haSelectWriteTracker = remember(session.api) { HaSelectWriteTracker() }
    var haSensorsUnsupported by remember(session.api, canReadHa) { mutableStateOf(false) }
    var haSelectsUnsupported by remember(session.api, canReadHa) { mutableStateOf(false) }
    var firmwareByPrinter by remember(session.api) {
        mutableStateOf<Map<Int, FirmwareUpdateInfo>>(emptyMap())
    }
    var firmwareUnsupported by remember(session.api, canReadFirmware) { mutableStateOf(false) }
    var firmwareRefreshNonce by remember(session.api) { mutableIntStateOf(0) }
    var firmwareDialogInfo by remember(session.api) { mutableStateOf<FirmwareUpdateInfo?>(null) }

    val printerIds = remember(printers) { printers.map { it.id }.sorted() }
    val activeApi by rememberUpdatedState(session.api)

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    suspend fun loadDashboard(isPull: Boolean) {
        if (isPull && isRefreshing) return
        if (isPull) {
            isRefreshing = true
        } else if (printers.isEmpty()) {
            initialLoading = true
        }
        errorMessage = null
        try {
            val (rows, plugs) = coroutineScope {
                val rowsDeferred = async { session.printers.listWithStatus() }
                val plugsDeferred = async { runCatchingNonCancel { session.extras.listSmartPlugs() } }
                rowsDeferred.await() to plugsDeferred.await()
            }
            val incomingStatuses = LinkedHashMap<Int, PrinterStatus>(rows.size)
            for (row in rows) {
                row.status?.let { incomingStatuses[row.printer.id] = it }
            }
            if (incomingStatuses.isNotEmpty()) {
                session.ws.seedStatuses(incomingStatuses)
            }
            val loadedPrinters = rows.map { it.printer }
            printers = loadedPrinters
            if (isPull && canReadFirmware && !firmwareUnsupported) {
                firmwareRefreshNonce++
            }

            if (plugs != null) {
                val matchedByPrinter = LinkedHashMap<Int, SmartPlug>()
                for (printer in loadedPrinters) {
                    SmartPlug.forPrinterCard(plugs, printer.id)?.let { matchedByPrinter[printer.id] = it }
                }
                val previous = plugReadings
                val uniquePlugIds = matchedByPrinter.values.map { it.id }.distinct()
                val fetchedStatuses: Map<Int, SmartPlugStatus?> = coroutineScope {
                    uniquePlugIds.map { plugId ->
                        async {
                            plugId to runCatchingNonCancel { session.extras.getSmartPlugStatus(plugId) }
                        }
                    }.awaitAll().toMap()
                }
                val nextReadings = LinkedHashMap<Int, SmartPlugReading>(matchedByPrinter.size)
                for ((printerId, plug) in matchedByPrinter) {
                    val status = fetchedStatuses[plug.id]
                        ?: previous[printerId]?.takeIf { it.plug.id == plug.id }?.status
                    nextReadings[printerId] = SmartPlugReading(plug = plug, status = status)
                }
                plugReadings = nextReadings
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val message = apiErrorMessage(e, "Could not load printers")
            if (printers.isEmpty()) {
                errorMessage = message
            } else {
                snackbarHostState.showSnackbar(message)
            }
        } finally {
            initialLoading = false
            isRefreshing = false
        }
    }

    LaunchedEffect(session.api) {
        loadDashboard(isPull = false)
    }

    LaunchedEffect(lifecycleOwner, session.api, canReadHa, printerIds) {
        if (!canReadHa || printerIds.isEmpty()) {
            haSensorsByPrinter = emptyMap()
            haSelectsByPrinter = emptyMap()
            return@LaunchedEffect
        }
        if (haSensorsUnsupported && haSelectsUnsupported) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                if (!haSensorsUnsupported) {
                    try {
                        haSensorsByPrinter = session.integrations.getBulkHaSensorReadings(printerIds)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ApiException) {
                        if (e.isIntegrationUnsupported() || e.isForbidden) {
                            haSensorsUnsupported = true
                            haSensorsByPrinter = emptyMap()
                        }
                    } catch (_: Throwable) {
                        // Keep previously loaded readings on transient failures.
                    }
                }
                if (!haSelectsUnsupported) {
                    try {
                        val pollStartedEpoch = haSelectWriteTracker.currentEpoch()
                        val fetched = session.integrations.getBulkHaSelectStates(printerIds, surface = "card")
                        val protectedIds = pendingHaSelectIds + haSelectWriteTracker.staleIdsSince(pollStartedEpoch)
                        val previous = haSelectsByPrinter
                        val merged = LinkedHashMap<Int, List<PrinterHaSelectState>>(fetched.size)
                        for ((pid, list) in fetched) {
                            merged[pid] = mergeHaSelectStates(previous[pid].orEmpty(), list, protectedIds)
                        }
                        haSelectsByPrinter = merged
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ApiException) {
                        if (e.isIntegrationUnsupported() || e.isForbidden) {
                            haSelectsUnsupported = true
                            haSelectsByPrinter = emptyMap()
                        }
                    } catch (_: Throwable) {
                        // Keep previously loaded select controls on transient failures.
                    }
                }
                if (haSensorsUnsupported && haSelectsUnsupported) return@repeatOnLifecycle
                delay(HA_POLL_INTERVAL_MS)
            }
        }
    }

    LaunchedEffect(session.api, canReadFirmware, printerIds, firmwareRefreshNonce) {
        if (!canReadFirmware || printerIds.isEmpty() || firmwareUnsupported) {
            if (!canReadFirmware || printerIds.isEmpty()) firmwareByPrinter = emptyMap()
            return@LaunchedEffect
        }
        try {
            firmwareByPrinter = session.integrations.getBulkFirmwareUpdates(printerIds)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isIntegrationUnsupported() || e.isForbidden) {
                firmwareUnsupported = true
                firmwareByPrinter = emptyMap()
            }
        } catch (_: Throwable) {
            // Firmware update checks are optional on the dashboard.
        }
    }

    fun chooseHaSelectOption(printerId: Int, item: PrinterHaSelectState, option: String) {
        if (!canControlHa || option == item.activeOption || item.id in pendingHaSelectIds) return
        val reqApi = session.api
        val reqTracker = haSelectWriteTracker
        pendingHaSelectIds = pendingHaSelectIds + item.id
        scope.launch {
            try {
                val updated = session.extras.chooseHaSelectOption(item.id, option)
                if (activeApi !== reqApi) return@launch
                reqTracker.recordWrite(updated.id)
                haSelectsByPrinter = haSelectsByPrinter.toMutableMap().apply {
                    val current = this[printerId].orEmpty()
                    this[printerId] = current.map { if (it.id == updated.id) updated else it }
                }
                snackbarHostState.showSnackbar("${updated.name}: ${updated.state ?: option}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (activeApi === reqApi) {
                    snackbarHostState.showSnackbar(apiErrorMessage(e, "Could not update ${item.name}"))
                }
            } finally {
                if (activeApi === reqApi) {
                    pendingHaSelectIds = pendingHaSelectIds - item.id
                }
            }
        }
    }

    fun requestEdit(printer: Printer) {
        when {
            isApiKey -> scope.launch { snackbarHostState.showSnackbar(API_KEY_EDIT_FORBIDDEN_MESSAGE) }
            !canEdit -> scope.launch { snackbarHostState.showSnackbar(EDIT_PERMISSION_DENIED_MESSAGE) }
            else -> editTarget = EditSheetTarget.Edit(printer)
        }
    }

    fun clearPlate(printer: Printer) {
        if (printer.id in clearingPrinterIds) return
        scope.launch {
            clearingPrinterIds = clearingPrinterIds + printer.id
            try {
                val accepted = session.printers.clearPlate(printer.id)
                if (accepted) {
                    session.ws.clearPlateGate(printer.id)
                    snackbarHostState.showSnackbar("Plate marked clear for ${printer.name}")
                } else {
                    snackbarHostState.showSnackbar("Clear plate is not supported by this server.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                snackbarHostState.showSnackbar(apiErrorMessage(e, "Could not clear plate"))
            } finally {
                clearingPrinterIds = clearingPrinterIds - printer.id
            }
        }
    }

    fun togglePlug(printer: Printer, reading: SmartPlugReading) {
        val plug = reading.plug
        if (plug.id in togglingPlugIds) return
        scope.launch {
            togglingPlugIds = togglingPlugIds + plug.id
            try {
                val currentlyOn = reading.isOn
                if (currentlyOn != null) {
                    session.extras.setSmartPlugPower(plug.id, !currentlyOn)
                } else {
                    session.extras.toggleSmartPlug(plug.id)
                }
                val updatedStatus = runCatchingNonCancel { session.extras.getSmartPlugStatus(plug.id) }
                plugReadings = plugReadings.toMutableMap().apply {
                    for ((pid, existing) in entries) {
                        if (existing.plug.id == plug.id) {
                            this[pid] = existing.copy(status = updatedStatus ?: existing.status)
                        }
                    }
                    this[printer.id] = reading.copy(status = updatedStatus ?: reading.status)
                }
                val label = plug.name ?: "Smart plug"
                val verb = when (currentlyOn) {
                    true -> "turned off"
                    false -> "turned on"
                    null -> "toggled"
                }
                snackbarHostState.showSnackbar("$label $verb")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                snackbarHostState.showSnackbar(apiErrorMessage(e, "Could not toggle smart plug"))
            } finally {
                togglingPlugIds = togglingPlugIds - plug.id
            }
        }
    }

    fun refreshSinglePrinter(printer: Printer) {
        scope.launch {
            try {
                session.printers.refreshStatus(printer.id)
                val latest = runCatchingNonCancel { session.printers.getStatusOrNull(printer.id) }
                latest?.let(session.ws::seedStatus)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                snackbarHostState.showSnackbar(apiErrorMessage(e, "Could not refresh status"))
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Printers",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        WsConnectionBadge(state = wsState)
                    }
                },
                actions = {
                    IconButton(
                        onClick = { scope.launch { loadDashboard(isPull = true) } },
                        enabled = !initialLoading && !isRefreshing,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh printers",
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            if (canAdd) {
                ExtendedFloatingActionButton(
                    onClick = { editTarget = EditSheetTarget.Create },
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Add printer") },
                )
            }
        },
    ) { innerPadding ->
        val currentError = errorMessage
        when {
            initialLoading && printers.isEmpty() -> {
                LoadingState(
                    message = "Loading printers…",
                    modifier = Modifier.padding(innerPadding),
                )
            }
            currentError != null && printers.isEmpty() -> {
                ErrorState(
                    message = currentError,
                    onRetry = { scope.launch { loadDashboard(isPull = false) } },
                    modifier = Modifier.padding(innerPadding),
                )
            }
            else -> {
                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = { scope.launch { loadDashboard(isPull = true) } },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (printers.isEmpty()) {
                        EmptyState(
                            icon = Icons.Rounded.Print,
                            title = "No printers configured",
                            subtitle = "Add a printer to monitor live status, temperatures, and controls.",
                            actionLabel = if (canAdd) "Add printer" else null,
                            onAction = if (canAdd) {
                                { editTarget = EditSheetTarget.Create }
                            } else {
                                null
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 12.dp,
                                bottom = if (canAdd) 88.dp else 20.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(
                                items = printers,
                                key = { it.id },
                            ) { printer ->
                                val status = wsStatuses[printer.id]
                                val plugReading = plugReadings[printer.id]
                                val fwInfo = firmwareByPrinter[printer.id]
                                PrinterDashboardCard(
                                    printer = printer,
                                    status = status,
                                    plugReading = plugReading,
                                    session = session,
                                    imageRevision = imageRevision,
                                    is24Hour = is24Hour,
                                    canViewCamera = canCamera,
                                    canClearPlate = canClear,
                                    isClearingPlate = printer.id in clearingPrinterIds,
                                    isTogglingPlug = plugReading?.plug?.id in togglingPlugIds,
                                    onOpen = { onOpenPrinter(printer.id) },
                                    onRequestEdit = { requestEdit(printer) },
                                    onOpenCamera = { onOpenCamera(printer.id, printer.name) },
                                    onClearPlate = { clearPlate(printer) },
                                    onRequestTogglePlug = {
                                        if (plugReading != null && plugReading.plug.canBeSwitched) {
                                            pendingPlugToggle = printer to plugReading
                                        }
                                    },
                                    onRefreshStatus = { refreshSinglePrinter(printer) },
                                    haSensors = haSensorsByPrinter[printer.id].orEmpty(),
                                    haSelects = haSelectsByPrinter[printer.id].orEmpty(),
                                    pendingHaSelectIds = pendingHaSelectIds,
                                    canControlHaSelects = canControlHa,
                                    onSelectHaOption = { item, option ->
                                        chooseHaSelectOption(printer.id, item, option)
                                    },
                                    firmwareUpdate = fwInfo,
                                    onOpenFirmwareUpdate = if (fwInfo != null) {
                                        { firmwareDialogInfo = fwInfo }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val plugDialog = pendingPlugToggle
    if (plugDialog != null) {
        val (printer, reading) = plugDialog
        val status = wsStatuses[printer.id]
        val plugName = reading.plug.name ?: "Smart plug"
        val currentlyOn = reading.isOn
        val cuttingActivePrint = currentlyOn == true && status?.isJobActive == true
        val title = when (currentlyOn) {
            true -> "Turn off $plugName?"
            false -> "Turn on $plugName?"
            null -> "Toggle $plugName?"
        }
        val body = if (cuttingActivePrint) {
            val stateWord = if (status.isPaused) "paused" else "printing"
            "${printer.name} is currently $stateWord. Turning off power will interrupt the job."
        } else {
            val verb = when (currentlyOn) {
                true -> "turn off"
                false -> "turn on"
                null -> "toggle"
            }
            "This will $verb $plugName linked to ${printer.name}."
        }
        val confirmLabel = when (currentlyOn) {
            true -> "Turn off"
            false -> "Turn on"
            null -> "Toggle"
        }
        ConfirmDialog(
            title = title,
            body = body,
            confirmLabel = confirmLabel,
            destructive = cuttingActivePrint,
            onConfirm = {
                pendingPlugToggle = null
                togglePlug(printer, reading)
            },
            onDismiss = { pendingPlugToggle = null },
        )
    }

    val activeFirmware = firmwareDialogInfo
    if (activeFirmware != null) {
        FirmwareUpdateDialog(
            info = activeFirmware,
            onDismiss = { firmwareDialogInfo = null },
        )
    }

    val activeSheet = editTarget
    if (activeSheet != null) {
        val initialPrinter = (activeSheet as? EditSheetTarget.Edit)?.printer
        EditPrinterSheet(
            session = session,
            printer = initialPrinter,
            onDismiss = { editTarget = null },
            onSaved = { saved ->
                val wasEditing = initialPrinter != null
                editTarget = null
                imageRevision++
                printers = if (wasEditing) {
                    printers.map { if (it.id == saved.id) saved else it }
                } else {
                    printers + saved
                }
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (wasEditing) "Saved ${saved.name}" else "Added ${saved.name}",
                    )
                    loadDashboard(isPull = false)
                }
            },
            onImageUpdated = { updated ->
                imageRevision++
                printers = printers.map { if (it.id == updated.id) updated else it }
            },
        )
    }
}

@Composable
internal fun WsConnectionBadge(state: WsConnectionState) {
    val (label, color) = when (state) {
        WsConnectionState.CONNECTED -> "Connected" to StatusGreen
        WsConnectionState.CONNECTING,
        WsConnectionState.WAITING_RETRY,
        -> "Reconnecting" to StatusAmber
        WsConnectionState.DISCONNECTED -> "Offline" to MaterialTheme.colorScheme.outline
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PrinterDashboardCard(
    printer: Printer,
    status: PrinterStatus?,
    plugReading: SmartPlugReading?,
    session: Session?,
    imageRevision: Int,
    is24Hour: Boolean,
    canViewCamera: Boolean,
    canClearPlate: Boolean,
    isClearingPlate: Boolean,
    isTogglingPlug: Boolean,
    onOpen: () -> Unit,
    onRequestEdit: () -> Unit,
    onOpenCamera: () -> Unit,
    onClearPlate: () -> Unit,
    onRequestTogglePlug: () -> Unit,
    onRefreshStatus: () -> Unit,
    haSensors: List<PrinterHaSensorReading> = emptyList(),
    haSelects: List<PrinterHaSelectState> = emptyList(),
    pendingHaSelectIds: Set<Int> = emptySet(),
    canControlHaSelects: Boolean = false,
    onSelectHaOption: (PrinterHaSelectState, String) -> Unit = { _, _ -> },
    firmwareUpdate: FirmwareUpdateInfo? = null,
    onOpenFirmwareUpdate: (() -> Unit)? = null,
) {
    val haptics = LocalHapticFeedback.current
    val traits = remember(printer, status) { printer.traits(status) }
    val isOnline = status?.connected == true
    val badge = printerStatusBadge(status)
    val modelText = printer.model?.trim()?.takeIf { it.isNotEmpty() }
        ?: status?.model?.trim()?.takeIf { it.isNotEmpty() }
    val showCamera = canViewCamera &&
        traits.hasCamera(status?.connected) &&
        (isOnline || printer.hasExternalCamera)
    val showClearPlate = canClearPlate && status?.awaitingPlateClear == true
    val activeHms = remember(status?.hmsErrors) {
        status?.hmsErrors?.filter { !it.isUserActionEcho }.orEmpty()
    }
    var menuExpanded by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(16.dp)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = cardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (status?.awaitingPlateClear == true) {
                StatusAmber.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        // Apply combinedClickable across the entire card surface so long-press Edit
        // triggers from any non-button area while nested action controls keep focus.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .combinedClickable(
                    hapticFeedbackEnabled = false,
                    onClickLabel = "Open printer details",
                    onLongClickLabel = "Edit printer",
                    onClick = onOpen,
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onRequestEdit()
                    },
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PrinterAvatar(
                    printer = printer,
                    session = session,
                    size = 52.dp,
                    cornerRadius = 12.dp,
                    imageRevision = imageRevision,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isOnline) StatusGreen else MaterialTheme.colorScheme.outline,
                                ),
                        )
                        Text(
                            text = printer.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (modelText != null) {
                            CompactTag(label = modelText)
                        }
                        if (!printer.provider.isBambu || modelText == null) {
                            CompactTag(
                                label = providerDisplayName(printer.provider),
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        if (!printer.active) {
                            CompactTag(
                                label = "Inactive",
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (firmwareUpdate?.updateAvailable == true && onOpenFirmwareUpdate != null) {
                            FirmwareUpdateBadge(
                                info = firmwareUpdate,
                                onClick = onOpenFirmwareUpdate,
                            )
                        }
                    }
                }
                StatusChip(label = badge.label, color = badge.color)
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Printer options",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Edit printer") },
                            leadingIcon = {
                                Icon(Icons.Rounded.Edit, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onRequestEdit()
                            },
                        )
                        if (showCamera) {
                            DropdownMenuItem(
                                text = { Text("Open camera") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Videocam, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onOpenCamera()
                                },
                            )
                        }
                        if (isOnline) {
                            DropdownMenuItem(
                                text = { Text("Refresh status") },
                                leadingIcon = {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onRefreshStatus()
                                },
                            )
                        }
                    }
                }
            }

            if (isOnline && activeHms.isNotEmpty()) {
                val first = activeHms.first()
                val summary = hmsLabel(first, first.description) ?: first.displayCode
                val label = if (activeHms.size == 1) {
                    summary
                } else {
                    "${activeHms.size} HMS warnings · $summary"
                }
                val isCritical = activeHms.any { it.level == 1 }
                val tint = if (isCritical) MaterialTheme.colorScheme.error else StatusAmber
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = tint.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, tint.copy(alpha = 0.4f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (status != null && status.isJobActive) {
                ActivePrintStrip(
                    printerId = printer.id,
                    status = status,
                    session = session,
                    is24Hour = is24Hour,
                )
            }

            if (status != null && isOnline) {
                val showNozzle2 = traits.dualNozzle ||
                    status.nozzle2Temp != null ||
                    status.nozzle2Target != null
                val tempItems = buildList {
                    formatTempCompact(status.nozzleTemp, status.nozzleTarget)?.let {
                        add((if (showNozzle2) "N1" else "N") to it)
                    }
                    if (showNozzle2) {
                        formatTempCompact(status.nozzle2Temp, status.nozzle2Target)?.let {
                            add("N2" to it)
                        }
                    }
                    formatTempCompact(status.bedTemp, status.bedTarget)?.let {
                        add("Bed" to it)
                    }
                    formatTempCompact(status.chamberTemp, status.chamberTarget)?.let {
                        add("Ch" to it)
                    }
                }
                if (tempItems.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for ((label, value) in tempItems) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeviceThermostat,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "$label $value",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (status != null && (status.ams.isNotEmpty() || status.vtTray.any { !it.isEmpty })) {
                val isRack = isRackPrinterModel(modelText)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    status.ams.forEachIndexed { unitIndex, unit ->
                        val amsId = unit.id ?: unitIndex
                        val isHt = unit.isAmsHt == true ||
                            unitAmsType(amsId, unit.amsType) == AmsType.N3S ||
                            unit.trays.size == 1
                        for ((trayId, tray) in resolveAmsTrays(unit)) {
                            AmsTrayPill(
                                label = formatSlotLabel(amsId, trayId, isHt, unit.amsType),
                                colorHex = if (tray.isEmpty) null else tray.trayColor,
                                material = if (tray.isEmpty) null else tray.trayType,
                                remainPct = if (tray.isEmpty) null else tray.remain,
                            )
                        }
                    }
                    val loadedExt = status.vtTray.filter { !it.isEmpty }
                    for (tray in loadedExt) {
                        AmsTrayPill(
                            label = externalTrayLabel(tray, status.vtTray.size, isRack),
                            colorHex = tray.trayColor,
                            material = tray.trayType,
                            remainPct = tray.remain,
                        )
                    }
                }
            }

            if (haSensors.isNotEmpty()) {
                HaSensorChipsRow(readings = haSensors)
            }

            if (haSelects.isNotEmpty()) {
                HaSelectChipsRow(
                    selects = haSelects,
                    pendingIds = pendingHaSelectIds,
                    canControl = canControlHaSelects,
                    onSelectOption = onSelectHaOption,
                )
            }

            if (showCamera || plugReading != null || showClearPlate) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showCamera) {
                        QuickActionPill(
                            label = "Camera",
                            onClick = onOpenCamera,
                            leading = {
                                Icon(
                                    imageVector = Icons.Rounded.Videocam,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        )
                    }
                    if (plugReading != null) {
                        val isOn = plugReading.isOn
                        val power = formatPowerWatts(plugReading.status?.effectivePowerW)
                        val stateLabel = when (isOn) {
                            true -> "On"
                            false -> "Off"
                            null -> plugReading.plug.name ?: "Plug"
                        }
                        val pillText = if (power != null) "$stateLabel · $power" else stateLabel
                        val tint = when (isOn) {
                            true -> StatusGreen
                            false -> MaterialTheme.colorScheme.onSurfaceVariant
                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        QuickActionPill(
                            label = pillText,
                            enabled = plugReading.plug.canBeSwitched && !isTogglingPlug,
                            onClick = onRequestTogglePlug,
                            leading = {
                                if (isTogglingPlug) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.PowerSettingsNew,
                                        contentDescription = null,
                                        tint = tint,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            },
                        )
                    }
                    if (showClearPlate) {
                        QuickActionPill(
                            label = "Clear plate",
                            enabled = !isClearingPlate,
                            tonal = true,
                            onClick = onClearPlate,
                            leading = {
                                if (isClearingPlate) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircleOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivePrintStrip(
    printerId: Int,
    status: PrinterStatus,
    session: Session?,
    is24Hour: Boolean,
) {
    val isPreview = LocalInspectionMode.current
    val context = LocalContext.current
    val previewLoader = remember(isPreview, context) {
        if (isPreview) ImageLoader.Builder(context).build() else null
    }
    val printTitle = activePrintTitle(status) ?: "Printing"
    val coverKey = status.coverUrl ?: printTitle
    val coverUrl = remember(session, isPreview, printerId, coverKey) {
        when {
            session != null -> session.printers.coverUrl(printerId).takeIf { it.isNotBlank() }
            isPreview -> status.coverUrl?.takeIf { it.isNotBlank() }
            else -> null
        }
    }
    var coverFailed by remember(coverUrl, coverKey) { mutableStateOf(false) }
    val etaText = formatRemainingAndEta(status, is24Hour)
    val barColor = if (status.isPaused) StatusAmber else StatusGreen

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val activeLoader = session?.imageLoader ?: previewLoader
            if (coverUrl != null && !coverFailed && activeLoader != null) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = printTitle,
                    imageLoader = activeLoader,
                    contentScale = ContentScale.Crop,
                    onError = { coverFailed = true },
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = printTitle,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (status.isPreparing) {
                    LinearProgressIndicator(
                        color = barColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { status.progressPercent / 100f },
                        color = barColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val left = buildString {
                        append("${status.progressPercent}%")
                        if (status.reportsLayers) {
                            append(" · Layer ${status.layerNum}/${status.totalLayers}")
                        }
                    }
                    Text(
                        text = left,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (etaText != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = etaText,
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

@Composable
private fun QuickActionPill(
    label: String,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    enabled: Boolean = true,
    tonal: Boolean = false,
) {
    val containerColor = if (tonal) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = if (tonal) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        color = containerColor,
        contentColor = contentColor,
        border = if (tonal) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            leading()
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
