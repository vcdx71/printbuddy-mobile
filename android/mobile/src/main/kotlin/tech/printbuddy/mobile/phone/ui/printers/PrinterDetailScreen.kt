package tech.printbuddy.mobile.phone.ui.printers

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.ImageLoader
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.AmsTray
import tech.printbuddy.mobile.phone.data.model.AmsType
import tech.printbuddy.mobile.phone.data.model.AmsUnit
import tech.printbuddy.mobile.phone.data.model.BedJogSupport
import tech.printbuddy.mobile.phone.data.model.EXTERNAL_TRAY_ID_BASE
import tech.printbuddy.mobile.phone.data.model.FilamentMapping
import tech.printbuddy.mobile.phone.data.model.FirmwareUpdateInfo
import tech.printbuddy.mobile.phone.data.model.HmsActions
import tech.printbuddy.mobile.phone.data.model.HmsCatalog
import tech.printbuddy.mobile.phone.data.model.HmsError
import tech.printbuddy.mobile.phone.data.model.LocationHaSensorReading
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterHaSelectState
import tech.printbuddy.mobile.phone.data.model.PrinterHaSensorReading
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.ServerFlavor
import tech.printbuddy.mobile.phone.data.model.SmartPlugReading
import tech.printbuddy.mobile.phone.data.model.formatSlotLabel
import tech.printbuddy.mobile.phone.data.model.hmsLabel
import tech.printbuddy.mobile.phone.data.model.isRackPrinterModel
import tech.printbuddy.mobile.phone.data.model.unitAmsType
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.repo.PrintersRepository
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.AmsTrayPill
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.SectionHeader
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import java.util.Locale
import kotlin.math.roundToInt

private val SPEED_MODES: List<Pair<Int, String>> = listOf(
    1 to "Silent",
    2 to "Standard",
    3 to "Sport",
    4 to "Ludicrous",
)

private val JOG_STEPS_MM: List<Double> = listOf(0.1, 1.0, 10.0)

private data class AmsSlotTarget(
    val amsId: Int,
    val trayId: Int,
    val isHt: Boolean,
    val amsType: Int?,
)

private data class TempEditTarget(
    val title: String,
    val currentTarget: Int,
    val maxTemp: Int,
    val presets: List<Int>,
    val apply: suspend (Int) -> Unit,
)

internal data class TempSlot(
    val label: String,
    val current: Double?,
    val target: Double?,
    val editable: Boolean,
    val maxTemp: Int,
    val presets: List<Int>,
    val apply: suspend (Int) -> Unit,
)

internal data class FanSlot(
    val key: String,
    val label: String,
    val percent: Int?,
    val editable: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PrinterDetailScreen(
    session: Session,
    printerId: Int,
    currentUser: CurrentUser?,
    hmsCatalog: HmsCatalog,
    serverFlavor: ServerFlavor,
    onBack: () -> Unit,
    onOpenCamera: (Int, String) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenPrinterFiles: ((Int, String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val authMode = session.profile.authMode
    val isApiKey = authMode == AuthMode.API_KEY
    val canEdit = canEditPrinter(currentUser, authMode)
    val canControl = canControlPrinter(currentUser, authMode)
    val canClear = canClearPlate(currentUser, authMode)
    val canCamera = canViewCamera(currentUser, authMode)
    val canPlateDetection = hasPermission(currentUser, authMode, Permissions.CAMERA_VIEW)
    val canRfid = hasPermission(currentUser, authMode, Permissions.PRINTERS_AMS_RFID)
    val canFiles = hasPermission(currentUser, authMode, Permissions.PRINTERS_FILES)
    val canReadFirmware = hasPermission(currentUser, authMode, Permissions.FIRMWARE_READ)
    val canReadHa = hasPermission(currentUser, authMode, Permissions.SMART_PLUGS_READ)
    val canControlHa = hasPermission(currentUser, authMode, Permissions.SMART_PLUGS_CONTROL)
    val canManageHa = hasPermission(currentUser, authMode, Permissions.SMART_PLUGS_CREATE) ||
        hasPermission(currentUser, authMode, Permissions.SMART_PLUGS_UPDATE) ||
        hasPermission(currentUser, authMode, Permissions.SMART_PLUGS_DELETE)
    val is24Hour = rememberIs24Hour()
    val lifecycleOwner = LocalLifecycleOwner.current

    val wsStatuses by session.ws.statuses.collectAsState()
    val liveStatus = wsStatuses[printerId]

    var printer by remember(session.api, printerId) { mutableStateOf<Printer?>(null) }
    var plugReading by remember(session.api, printerId) { mutableStateOf<SmartPlugReading?>(null) }
    var bedJogSupport by remember(session.api, printerId, serverFlavor) {
        mutableStateOf(BedJogSupport.UNKNOWN)
    }
    var bedJogChecked by remember(session.api, printerId, serverFlavor) { mutableStateOf(false) }
    var imageRevision by remember(session.api, printerId) { mutableIntStateOf(0) }
    var initialLoading by remember(session.api, printerId) { mutableStateOf(true) }
    var isRefreshing by remember(session.api, printerId) { mutableStateOf(false) }
    var errorMessage by remember(session.api, printerId) { mutableStateOf<String?>(null) }
    var busyKey by remember(session.api, printerId) { mutableStateOf<String?>(null) }

    var showEditSheet by remember(session.api, printerId) { mutableStateOf(false) }
    var showStopDialog by remember(session.api, printerId) { mutableStateOf(false) }
    var showPlugConfirm by remember(session.api, printerId) { mutableStateOf(false) }
    var pendingHmsAction by remember(session.api, printerId) {
        mutableStateOf<Pair<HmsError, String>?>(null)
    }
    var tempDialog by remember(session.api, printerId) { mutableStateOf<TempEditTarget?>(null) }
    var jogStepMm by remember(session.api, printerId) { mutableDoubleStateOf(1.0) }
    var overflowExpanded by remember(session.api, printerId) { mutableStateOf(false) }

    var firmwareUpdate by remember(session.api, printerId) { mutableStateOf<FirmwareUpdateInfo?>(null) }
    var showFirmwareDialog by remember(session.api, printerId) { mutableStateOf(false) }
    var firmwareRefreshNonce by remember(session.api, printerId) { mutableIntStateOf(0) }

    var haSensors by remember(session.api, printerId) {
        mutableStateOf<List<PrinterHaSensorReading>>(emptyList())
    }
    var locationHaSensors by remember(session.api, printerId) {
        mutableStateOf<List<LocationHaSensorReading>>(emptyList())
    }
    var haSelects by remember(session.api, printerId) {
        mutableStateOf<List<PrinterHaSelectState>>(emptyList())
    }
    var pendingHaSelectIds by remember(session.api, printerId) { mutableStateOf<Set<Int>>(emptySet()) }
    val haSelectWriteTracker = remember(session.api, printerId) { HaSelectWriteTracker() }
    var haSensorsUnsupported by remember(session.api, printerId, canReadHa) { mutableStateOf(false) }
    var haSelectsUnsupported by remember(session.api, printerId, canReadHa) { mutableStateOf(false) }
    var haRefreshNonce by remember(session.api, printerId) { mutableIntStateOf(0) }
    var resolvedLocationId by remember(session.api, printer?.location) { mutableStateOf<Int?>(null) }
    var locationResolved by remember(session.api, printer?.location) { mutableStateOf(false) }

    var showSkipObjects by remember(session.api, printerId) { mutableStateOf(false) }
    var showAmsDrying by remember(session.api, printerId) { mutableStateOf(false) }
    var showMotionDialog by remember(session.api, printerId) { mutableStateOf(false) }
    var showKProfiles by remember(session.api, printerId) { mutableStateOf(false) }
    var showHistory by remember(session.api, printerId) { mutableStateOf(false) }
    var showPlateDetection by remember(session.api, printerId) { mutableStateOf(false) }
    var showManageHa by remember(session.api, printerId) { mutableStateOf(false) }
    var activeSlotTarget by remember(session.api, printerId) { mutableStateOf<AmsSlotTarget?>(null) }

    val activeApi by rememberUpdatedState(session.api)
    val activePrinterId by rememberUpdatedState(printerId)

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    suspend fun loadDetail(isRefresh: Boolean) {
        if (isRefresh && isRefreshing) return
        if (isRefresh) {
            isRefreshing = true
        } else if (printer == null) {
            initialLoading = true
        }
        errorMessage = null
        try {
            val loaded = coroutineScope {
                val printerDef = async { session.printers.get(printerId) }
                val statusDef = async { session.printers.getStatusOrNull(printerId) }
                val plugDef = async {
                    runCatchingNonCancel { session.extras.getSmartPlugForPrinter(printerId) }
                }
                // Always inspect GET /openapi.json fresh; never cache bed-jog sign convention.
                val jogDef = async {
                    runCatchingNonCancel { session.printers.fetchBedJogSupport(serverFlavor) }
                }
                Triple(printerDef.await(), statusDef.await(), plugDef.await() to jogDef.await())
            }
            val (loadedPrinter, loadedStatus, extras) = loaded
            printer = loadedPrinter
            loadedStatus?.let(session.ws::seedStatus)
            plugReading = extras.first
            bedJogSupport = extras.second ?: BedJogSupport.UNKNOWN
            bedJogChecked = true
            if (isRefresh && loadedStatus?.connected == true) {
                runCatchingNonCancel { session.printers.refreshStatus(printerId) }
            }
            if (isRefresh && canReadFirmware) {
                firmwareRefreshNonce++
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val message = apiErrorMessage(e, "Could not load printer")
            if (printer == null) {
                errorMessage = message
            } else {
                snackbarHostState.showSnackbar(message)
            }
        } finally {
            initialLoading = false
            isRefreshing = false
        }
    }

    LaunchedEffect(session.api, printerId, serverFlavor) {
        loadDetail(isRefresh = false)
    }

    LaunchedEffect(session.api, printerId, canReadFirmware, firmwareRefreshNonce) {
        if (!canReadFirmware || printerId <= 0) {
            firmwareUpdate = null
            return@LaunchedEffect
        }
        try {
            firmwareUpdate = session.integrations.getPrinterFirmwareUpdate(printerId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isIntegrationUnsupported() || e.isForbidden) firmwareUpdate = null
        } catch (_: Throwable) {
            // Keep existing firmware badge state on transient errors.
        }
    }

    LaunchedEffect(lifecycleOwner, session.api, printerId, canReadHa, haRefreshNonce) {
        if (!canReadHa || printerId <= 0) {
            haSensors = emptyList()
            haSelects = emptyList()
            return@LaunchedEffect
        }
        if (haSensorsUnsupported && haSelectsUnsupported) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                if (!haSensorsUnsupported) {
                    try {
                        haSensors = session.integrations.getPrinterHaSensorReadings(printerId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ApiException) {
                        if (e.isIntegrationUnsupported() || e.isForbidden) {
                            haSensorsUnsupported = true
                            haSensors = emptyList()
                        }
                    } catch (_: Throwable) {
                        // Keep previously loaded sensor readings on transient errors.
                    }
                }
                if (!haSelectsUnsupported) {
                    try {
                        val pollStartedEpoch = haSelectWriteTracker.currentEpoch()
                        val fetched = session.extras.getHaSelectStates(printerId)
                        val protectedIds = pendingHaSelectIds + haSelectWriteTracker.staleIdsSince(pollStartedEpoch)
                        haSelects = mergeHaSelectStates(haSelects, fetched, protectedIds)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ApiException) {
                        if (e.isIntegrationUnsupported() || e.isForbidden) {
                            haSelectsUnsupported = true
                            haSelects = emptyList()
                        }
                    } catch (_: Throwable) {
                        // Keep previously loaded selects on transient errors.
                    }
                }
                if (haSensorsUnsupported && haSelectsUnsupported) return@repeatOnLifecycle
                delay(HA_POLL_INTERVAL_MS)
            }
        }
    }

    LaunchedEffect(session.api, printer?.location, canReadHa, haRefreshNonce) {
        val locName = printer?.location?.trim()?.takeIf { it.isNotEmpty() }
        if (!canReadHa || locName == null) {
            locationHaSensors = emptyList()
            return@LaunchedEffect
        }
        try {
            var locId = resolvedLocationId
            if (!locationResolved) {
                val locations = session.integrations.listPrinterLocations()
                val match = locations.firstOrNull { it.name == locName && it.id != null }
                    ?: locations.firstOrNull { it.name.equals(locName, ignoreCase = true) && it.id != null }
                locId = match?.id
                resolvedLocationId = locId
                locationResolved = true
            }
            locationHaSensors = if (locId != null) {
                session.integrations.getLocationHaSensorReadings(locId)
            } else {
                emptyList()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.isIntegrationUnsupported() || e.isForbidden) locationHaSensors = emptyList()
        } catch (_: Throwable) {
            // Keep existing location readings on transient errors.
        }
    }

    fun chooseHaSelectOption(item: PrinterHaSelectState, option: String) {
        if (!canControlHa || option == item.activeOption || item.id in pendingHaSelectIds) return
        val reqApi = session.api
        val reqPrinterId = printerId
        val reqTracker = haSelectWriteTracker
        pendingHaSelectIds = pendingHaSelectIds + item.id
        scope.launch {
            try {
                val updated = session.extras.chooseHaSelectOption(item.id, option)
                if (activeApi !== reqApi || activePrinterId != reqPrinterId) return@launch
                reqTracker.recordWrite(updated.id)
                haSelects = haSelects.map { if (it.id == updated.id) updated else it }
                snackbarHostState.showSnackbar("${updated.name}: ${updated.state ?: option}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (activeApi === reqApi && activePrinterId == reqPrinterId) {
                    snackbarHostState.showSnackbar(apiErrorMessage(e, "Could not update ${item.name}"))
                }
            } finally {
                if (activeApi === reqApi && activePrinterId == reqPrinterId) {
                    pendingHaSelectIds = pendingHaSelectIds - item.id
                }
            }
        }
    }

    fun runAction(key: String, successMessage: String? = null, block: suspend () -> Unit) {
        if (busyKey != null) return
        scope.launch {
            busyKey = key
            try {
                block()
                if (!successMessage.isNullOrBlank()) {
                    snackbarHostState.showSnackbar(successMessage)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                snackbarHostState.showSnackbar(apiErrorMessage(e, "Action failed"))
            } finally {
                if (busyKey == key) busyKey = null
            }
        }
    }

    fun executePlugToggle(reading: SmartPlugReading) {
        val plug = reading.plug
        val currentlyOn = reading.isOn
        val verb = when (currentlyOn) {
            true -> "turned off"
            false -> "turned on"
            null -> "toggled"
        }
        runAction("plug", "${plug.name ?: "Smart plug"} $verb") {
            if (currentlyOn != null) {
                session.extras.setSmartPlugPower(plug.id, !currentlyOn)
            } else {
                session.extras.toggleSmartPlug(plug.id)
            }
            val refreshed = runCatchingNonCancel { session.extras.getSmartPlugStatus(plug.id) }
            plugReading = reading.copy(status = refreshed ?: reading.status)
        }
    }

    val currentPrinter = printer
    val traits = remember(currentPrinter, liveStatus) { currentPrinter?.traits(liveStatus) }
    val isOnline = liveStatus?.connected == true
    val showCamera = currentPrinter != null &&
        traits != null &&
        canCamera &&
        traits.hasCamera(liveStatus?.connected) &&
        (isOnline || currentPrinter.hasExternalCamera)
    val canSkipObjectsAction = currentPrinter != null &&
        traits != null &&
        canControl &&
        traits.canSkipObjects &&
        liveStatus?.isJobActive == true
    val hasDryerAms = liveStatus?.ams.orEmpty().withIndex().any { (idx, unit) ->
        unit.isDryerCapable(unit.id ?: idx)
    }
    val canAmsDryingAction = currentPrinter != null &&
        traits != null &&
        traits.isBambu &&
        (liveStatus?.supportsDrying == true || hasDryerAms)
    val canMotionDialogAction = currentPrinter != null &&
        traits != null &&
        canControl &&
        isOnline &&
        (
            traits.canSendGcode ||
                traits.dualNozzle ||
                (currentPrinter.nozzleCount ?: 0) >= 2 ||
                traits.hasAirduct ||
                liveStatus?.airductMode != null
            )
    val canKProfilesAction = currentPrinter != null &&
        traits != null &&
        traits.isBambu &&
        isOnline
    val canPlateDetectionAction = currentPrinter != null &&
        traits != null &&
        canPlateDetection &&
        traits.hasCamera(liveStatus?.connected) &&
        (isOnline || currentPrinter.hasExternalCamera)
    val canPrinterFilesAction = currentPrinter != null &&
        traits != null &&
        onOpenPrinterFiles != null &&
        canFiles &&
        traits.canBrowseFiles
    val canManageHaAction = currentPrinter != null && (canReadHa || canManageHa)

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = currentPrinter?.name ?: "Printer #$printerId",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (currentPrinter != null) {
                            val model = currentPrinter.model?.trim()?.takeIf { it.isNotEmpty() }
                                ?: liveStatus?.model?.trim()?.takeIf { it.isNotEmpty() }
                            val sub = listOfNotNull(
                                model,
                                providerDisplayName(currentPrinter.provider),
                            ).joinToString(" · ")
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    if (showCamera) {
                        IconButton(onClick = { onOpenCamera(currentPrinter.id, currentPrinter.name) }) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = "Open camera",
                            )
                        }
                    }
                    if (currentPrinter != null && (canEdit || isApiKey)) {
                        IconButton(
                            onClick = {
                                if (isApiKey) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar(API_KEY_EDIT_FORBIDDEN_MESSAGE)
                                    }
                                } else {
                                    showEditSheet = true
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit printer",
                            )
                        }
                    }
                    IconButton(
                        onClick = { scope.launch { loadDetail(isRefresh = true) } },
                        enabled = !initialLoading && !isRefreshing,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh printer",
                        )
                    }
                    if (currentPrinter != null) {
                        Box {
                            IconButton(onClick = { overflowExpanded = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "More tools",
                                )
                            }
                            DropdownMenu(
                                expanded = overflowExpanded,
                                onDismissRequest = { overflowExpanded = false },
                            ) {
                                if (canSkipObjectsAction) {
                                    DropdownMenuItem(
                                        text = { Text("Skip objects") },
                                        leadingIcon = { Icon(Icons.Rounded.Checklist, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showSkipObjects = true
                                        },
                                    )
                                }
                                if (canAmsDryingAction) {
                                    DropdownMenuItem(
                                        text = { Text("AMS drying") },
                                        leadingIcon = { Icon(Icons.Rounded.Thermostat, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showAmsDrying = true
                                        },
                                    )
                                }
                                if (canMotionDialogAction) {
                                    DropdownMenuItem(
                                        text = { Text("Motion & extruder") },
                                        leadingIcon = { Icon(Icons.Rounded.SwapHoriz, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showMotionDialog = true
                                        },
                                    )
                                }
                                if (canKProfilesAction) {
                                    DropdownMenuItem(
                                        text = { Text("K-profiles") },
                                        leadingIcon = { Icon(Icons.Rounded.Speed, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showKProfiles = true
                                        },
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("History") },
                                    leadingIcon = { Icon(Icons.Rounded.BarChart, contentDescription = null) },
                                    onClick = {
                                        overflowExpanded = false
                                        showHistory = true
                                    },
                                )
                                if (canPlateDetectionAction) {
                                    DropdownMenuItem(
                                        text = { Text("Plate detection") },
                                        leadingIcon = { Icon(Icons.Rounded.CropFree, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showPlateDetection = true
                                        },
                                    )
                                }
                                if (canPrinterFilesAction) {
                                    DropdownMenuItem(
                                        text = { Text("Printer files") },
                                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            onOpenPrinterFiles?.invoke(currentPrinter.id, currentPrinter.name)
                                        },
                                    )
                                }
                                if (canManageHaAction) {
                                    DropdownMenuItem(
                                        text = { Text("Home Assistant") },
                                        leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showManageHa = true
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        val currentError = errorMessage
        when {
            initialLoading && currentPrinter == null -> {
                LoadingState(
                    message = "Loading printer…",
                    modifier = Modifier.padding(innerPadding),
                )
            }
            currentError != null && currentPrinter == null -> {
                ErrorState(
                    message = currentError,
                    onRetry = { scope.launch { loadDetail(isRefresh = false) } },
                    modifier = Modifier.padding(innerPadding),
                )
            }
            currentPrinter != null && traits != null -> {
                val visibleHms = remember(liveStatus?.hmsErrors) {
                    liveStatus?.hmsErrors?.filter { !it.isUserActionEcho }.orEmpty()
                }
                val modelText = currentPrinter.model?.trim()?.takeIf { it.isNotEmpty() }
                    ?: liveStatus?.model?.trim()?.takeIf { it.isNotEmpty() }

                val showPrintControls = canControl && liveStatus != null && liveStatus.connected && (
                    liveStatus.isJobActive ||
                        traits.canSetSpeed ||
                        traits.canControlChamberLight
                    )

                val tempSlots = if (liveStatus != null && isOnline) {
                    val showNozzle2 = traits.dualNozzle ||
                        liveStatus.nozzle2Temp != null ||
                        liveStatus.nozzle2Target != null
                    val chamberMax = minOf(
                        liveStatus.chamberTempMax?.roundToInt() ?: PrintersRepository.MAX_CHAMBER_TEMP_C,
                        PrintersRepository.MAX_CHAMBER_TEMP_C,
                    ).coerceAtLeast(0)
                    buildList {
                        if (traits.canSetNozzleTemp || liveStatus.nozzleTemp != null || liveStatus.nozzleTarget != null) {
                            add(
                                TempSlot(
                                    label = if (showNozzle2) "Nozzle 1" else "Nozzle",
                                    current = liveStatus.nozzleTemp,
                                    target = liveStatus.nozzleTarget,
                                    editable = canControl && traits.canSetNozzleTemp,
                                    maxTemp = 320,
                                    presets = listOf(0, 170, 200, 220, 250),
                                    apply = { session.printers.setNozzleTemperature(printerId, it, nozzle = 0) },
                                ),
                            )
                        }
                        if (showNozzle2) {
                            add(
                                TempSlot(
                                    label = "Nozzle 2",
                                    current = liveStatus.nozzle2Temp,
                                    target = liveStatus.nozzle2Target,
                                    editable = canControl && traits.canSetNozzleTemp,
                                    maxTemp = 320,
                                    presets = listOf(0, 170, 200, 220, 250),
                                    apply = { session.printers.setNozzleTemperature(printerId, it, nozzle = 1) },
                                ),
                            )
                        }
                        if (traits.canSetBedTemp || liveStatus.bedTemp != null || liveStatus.bedTarget != null) {
                            add(
                                TempSlot(
                                    label = "Bed",
                                    current = liveStatus.bedTemp,
                                    target = liveStatus.bedTarget,
                                    editable = canControl && traits.canSetBedTemp,
                                    maxTemp = 140,
                                    presets = listOf(0, 45, 55, 65, 80, 100),
                                    apply = { session.printers.setBedTemperature(printerId, it) },
                                ),
                            )
                        }
                        if (traits.hasChamberHeater || liveStatus.chamberTemp != null || liveStatus.chamberTarget != null) {
                            add(
                                TempSlot(
                                    label = "Chamber",
                                    current = liveStatus.chamberTemp,
                                    target = liveStatus.chamberTarget,
                                    editable = canControl && traits.hasChamberHeater,
                                    maxTemp = chamberMax,
                                    presets = listOf(0, 40, 50, 60).filter { it <= chamberMax },
                                    apply = { session.printers.setChamberTemperature(printerId, it) },
                                ),
                            )
                        }
                    }
                } else {
                    emptyList()
                }

                val fanSlots = if (liveStatus != null && isOnline) {
                    buildList {
                        val fans = liveStatus.fanSpeeds
                        if (traits.canSetFanOf("part") || fans.part != null) {
                            add(FanSlot("part", "Part cooling", fans.part, canControl && traits.canSetFanOf("part")))
                        }
                        if ((traits.canSetFanOf("aux") && traits.isBambu) || fans.aux != null) {
                            add(FanSlot("aux", "Auxiliary", fans.aux, canControl && traits.canSetFanOf("aux")))
                        }
                        if ((traits.canSetFanOf("chamber") && (fans.chamber != null || liveStatus.exhaustFanPresent == true)) || fans.chamber != null) {
                            add(FanSlot("chamber", "Chamber", fans.chamber, canControl && traits.canSetFanOf("chamber")))
                        }
                        if (fans.aux2 != null) {
                            add(FanSlot("aux2", "Auxiliary 2", fans.aux2, canControl && traits.canSetFanOf("aux2")))
                        }
                    }
                } else {
                    emptyList()
                }

                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = { scope.launch { loadDetail(isRefresh = true) } },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item(key = "header") {
                            val fw = firmwareUpdate
                            DetailHeaderCard(
                                printer = currentPrinter,
                                status = liveStatus,
                                session = session,
                                imageRevision = imageRevision,
                                hmsCatalog = hmsCatalog,
                                is24Hour = is24Hour,
                                canClearPlate = canClear,
                                clearingPlate = busyKey == "clear_plate",
                                onClearPlate = {
                                    runAction("clear_plate") {
                                        val accepted = session.printers.clearPlate(printerId)
                                        if (accepted) {
                                            session.ws.clearPlateGate(printerId)
                                            snackbarHostState.showSnackbar("Plate marked clear")
                                        } else {
                                            snackbarHostState.showSnackbar("Clear plate is not supported by this server.")
                                        }
                                    }
                                },
                                onOpenQueue = onOpenQueue,
                                firmwareUpdate = fw,
                                onOpenFirmwareUpdate = if (fw != null) {
                                    { showFirmwareDialog = true }
                                } else {
                                    null
                                },
                            )
                        }

                        item(key = "tools") {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (canSkipObjectsAction) {
                                    AssistChip(
                                        onClick = { showSkipObjects = true },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Checklist, null, Modifier.size(16.dp))
                                        },
                                        label = { Text("Skip objects") },
                                    )
                                }
                                if (canAmsDryingAction) {
                                    AssistChip(
                                        onClick = { showAmsDrying = true },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Thermostat, null, Modifier.size(16.dp))
                                        },
                                        label = { Text("AMS drying") },
                                    )
                                }
                                if (canMotionDialogAction) {
                                    AssistChip(
                                        onClick = { showMotionDialog = true },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.SwapHoriz, null, Modifier.size(16.dp))
                                        },
                                        label = { Text("Motion & extruder") },
                                    )
                                }
                                if (canKProfilesAction) {
                                    AssistChip(
                                        onClick = { showKProfiles = true },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Speed, null, Modifier.size(16.dp))
                                        },
                                        label = { Text("K-profiles") },
                                    )
                                }
                                AssistChip(
                                    onClick = { showHistory = true },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.BarChart, null, Modifier.size(16.dp))
                                    },
                                    label = { Text("History") },
                                )
                                if (canPlateDetectionAction) {
                                    AssistChip(
                                        onClick = { showPlateDetection = true },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.CropFree, null, Modifier.size(16.dp))
                                        },
                                        label = { Text("Plate detection") },
                                    )
                                }
                                if (canPrinterFilesAction) {
                                    AssistChip(
                                        onClick = {
                                            onOpenPrinterFiles?.invoke(currentPrinter.id, currentPrinter.name)
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.FolderOpen, null, Modifier.size(16.dp))
                                        },
                                        label = { Text("Files") },
                                    )
                                }
                                if (canManageHaAction) {
                                    AssistChip(
                                        onClick = { showManageHa = true },
                                        leadingIcon = {
                                            Icon(Icons.Rounded.Tune, null, Modifier.size(16.dp))
                                        },
                                        label = { Text("Home Assistant") },
                                    )
                                }
                            }
                        }

                        if (traits.hasHms && isOnline && visibleHms.isNotEmpty()) {
                            item(key = "hms") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SectionHeader(
                                        title = "HMS faults (${visibleHms.size})",
                                        trailing = if (canControl && isOnline) {
                                            {
                                                TextButton(
                                                    enabled = busyKey == null,
                                                    onClick = {
                                                        runAction("hms_dismiss") {
                                                            val latest = session.printers.dismissHmsAndPoll(printerId)
                                                            latest?.let(session.ws::seedStatus)
                                                            val remaining = latest?.hmsErrors
                                                                ?.count { !it.isUserActionEcho }
                                                                ?: 0
                                                            snackbarHostState.showSnackbar(
                                                                if (remaining == 0) {
                                                                    "HMS faults cleared"
                                                                } else {
                                                                    "$remaining standing fault(s) still active"
                                                                },
                                                            )
                                                        }
                                                    },
                                                ) {
                                                    if (busyKey == "hms_dismiss") {
                                                        CircularProgressIndicator(
                                                            modifier = Modifier.size(14.dp),
                                                            strokeWidth = 2.dp,
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                    }
                                                    Text("Dismiss all")
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                    visibleHms.forEachIndexed { idx, error ->
                                        key(error.dedupKey, idx) {
                                            HmsFaultCard(
                                                error = error,
                                                hmsCatalog = hmsCatalog,
                                                canExecute = canControl && isOnline && busyKey == null,
                                                onExecuteAction = { action ->
                                                    val fullCode = error.fullCode
                                                    if (fullCode.isNullOrBlank()) return@HmsFaultCard
                                                    if (HmsActions.requiresConfirmation(action)) {
                                                        pendingHmsAction = error to action
                                                    } else {
                                                        val label = HmsActions.labelOrNull(action) ?: action
                                                        runAction("hms_$action", "Sent: $label") {
                                                            session.printers.hmsAction(
                                                                printerId = printerId,
                                                                printErrorFullCode = fullCode,
                                                                action = action,
                                                                jobId = error.jobId,
                                                            )
                                                        }
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (showPrintControls) {
                            item(key = "controls") {
                                DetailSectionCard(title = "Print controls") {
                                    if (liveStatus.isJobActive) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            FilledTonalButton(
                                                onClick = {
                                                    if (liveStatus.isPaused) {
                                                        runAction("resume", "Print resumed") {
                                                            session.printers.resume(printerId)
                                                        }
                                                    } else {
                                                        runAction("pause", "Print paused") {
                                                            session.printers.pause(printerId)
                                                        }
                                                    }
                                                },
                                                enabled = busyKey == null,
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Icon(
                                                    imageVector = if (liveStatus.isPaused) {
                                                        Icons.Rounded.PlayArrow
                                                    } else {
                                                        Icons.Rounded.Pause
                                                    },
                                                    contentDescription = null,
                                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                                )
                                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                                Text(if (liveStatus.isPaused) "Resume" else "Pause")
                                            }
                                            OutlinedButton(
                                                onClick = { showStopDialog = true },
                                                enabled = busyKey == null,
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    contentColor = MaterialTheme.colorScheme.error,
                                                ),
                                                border = BorderStroke(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.error.copy(alpha = 0.6f),
                                                ),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Stop,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                                )
                                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                                Text("Stop")
                                            }
                                        }
                                    }

                                    if (traits.canSetSpeed) {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = "Speed",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                for ((mode, label) in SPEED_MODES) {
                                                    FilterChip(
                                                        selected = liveStatus.speedLevel == mode,
                                                        enabled = busyKey == null,
                                                        onClick = {
                                                            runAction("speed_$mode", "Speed set to $label") {
                                                                session.printers.setSpeed(printerId, mode)
                                                            }
                                                        },
                                                        label = { Text(label) },
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (traits.canControlChamberLight) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Lightbulb,
                                                contentDescription = null,
                                                tint = if (liveStatus.chamberLightOn == true) {
                                                    StatusAmber
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(20.dp),
                                            )
                                            Text(
                                                text = "Chamber light",
                                                style = MaterialTheme.typography.bodyMedium,
                                                modifier = Modifier.weight(1f),
                                            )
                                            Switch(
                                                checked = liveStatus.chamberLightOn == true,
                                                enabled = busyKey == null,
                                                onCheckedChange = { on ->
                                                    runAction("light") {
                                                        session.printers.setLight(printerId, on)
                                                    }
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (tempSlots.isNotEmpty() || fanSlots.isNotEmpty()) {
                            item(key = "temps_fans") {
                                DetailSectionCard(title = "Temperatures & fans") {
                                    if (tempSlots.isNotEmpty()) {
                                        for (pair in tempSlots.chunked(2)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                for (slot in pair) {
                                                    TemperatureTile(
                                                        slot = slot,
                                                        enabled = slot.editable && busyKey == null,
                                                        onClick = {
                                                            tempDialog = TempEditTarget(
                                                                title = slot.label,
                                                                currentTarget = slot.target?.roundToInt()?.coerceIn(0, slot.maxTemp) ?: 0,
                                                                maxTemp = slot.maxTemp,
                                                                presets = slot.presets,
                                                                apply = slot.apply,
                                                            )
                                                        },
                                                        modifier = Modifier.weight(1f),
                                                    )
                                                }
                                                if (pair.size == 1) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                    if (tempSlots.isNotEmpty() && fanSlots.isNotEmpty()) {
                                        HorizontalDivider()
                                    }
                                    for (fan in fanSlots) {
                                        FanControlRow(
                                            fan = fan,
                                            enabled = fan.editable && busyKey == null,
                                            onCommit = { pct ->
                                                runAction("fan_${fan.key}") {
                                                    session.printers.setFanSpeed(printerId, fan.key, pct)
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        if (canControl && traits.canJogBed && isOnline) {
                            item(key = "motion") {
                                val resolvedModel = traits.bambuModel ?: modelText
                                val probeDistance = BedJogSupport.distance(
                                    up = true,
                                    step = jogStepMm,
                                    model = resolvedModel,
                                    support = bedJogSupport,
                                    isBambu = traits.isBambu,
                                )
                                val bedJogSafe = bedJogChecked && probeDistance != null
                                val motionIdle = !liveStatus.isJobActive
                                val zEnabled = bedJogSafe && motionIdle && busyKey == null
                                val safetyHint: String? = when {
                                    !bedJogChecked -> "Checking server bed-jog safety convention…"
                                    !motionIdle -> "Motion controls are disabled while a print is active."
                                    traits.isBambu && resolvedModel.isNullOrBlank() ->
                                        "Set the printer model in Edit printer before using Z jog."
                                    probeDistance == null ->
                                        "Z jog is disabled for safety because this server did not report its bed-jog direction convention in OpenAPI."
                                    else -> null
                                }
                                val upLabel = when {
                                    !traits.isBambu -> "Z +"
                                    traits.bedSlinger -> "Nozzle up"
                                    else -> "Bed up"
                                }
                                val downLabel = when {
                                    !traits.isBambu -> "Z -"
                                    traits.bedSlinger -> "Nozzle down"
                                    else -> "Bed down"
                                }

                                DetailSectionCard(
                                    title = "Motion & bed jog",
                                    trailing = if (canMotionDialogAction) {
                                        {
                                            TextButton(onClick = { showMotionDialog = true }) {
                                                Text("XY / Extruder")
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                ) {
                                    val pos = liveStatus.position
                                    if (pos != null) {
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "Position: X %.1f · Y %.1f · Z %.1f mm",
                                                pos.x,
                                                pos.y,
                                                pos.z,
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        itemVerticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        FilledTonalButton(
                                            onClick = {
                                                runAction("home", "Homing all axes") {
                                                    session.printers.home(printerId)
                                                }
                                            },
                                            enabled = motionIdle && busyKey == null,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Home,
                                                contentDescription = null,
                                                modifier = Modifier.size(ButtonDefaults.IconSize),
                                            )
                                            Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                            Text("Home")
                                        }
                                        for (step in JOG_STEPS_MM) {
                                            FilterChip(
                                                selected = jogStepMm == step,
                                                enabled = zEnabled,
                                                onClick = { jogStepMm = step },
                                                label = { Text("${formatDoubleCompact(step)} mm") },
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                runAction("jog_up") {
                                                    val sent = session.printers.bedJogStep(
                                                        printerId = printerId,
                                                        up = true,
                                                        step = jogStepMm,
                                                        model = resolvedModel,
                                                        support = bedJogSupport,
                                                        isBambu = traits.isBambu,
                                                    )
                                                    if (!sent) {
                                                        snackbarHostState.showSnackbar("Bed jog blocked for safety.")
                                                    }
                                                }
                                            },
                                            enabled = zEnabled,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ArrowUpward,
                                                contentDescription = null,
                                                modifier = Modifier.size(ButtonDefaults.IconSize),
                                            )
                                            Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                            Text(upLabel)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                runAction("jog_down") {
                                                    val sent = session.printers.bedJogStep(
                                                        printerId = printerId,
                                                        up = false,
                                                        step = jogStepMm,
                                                        model = resolvedModel,
                                                        support = bedJogSupport,
                                                        isBambu = traits.isBambu,
                                                    )
                                                    if (!sent) {
                                                        snackbarHostState.showSnackbar("Bed jog blocked for safety.")
                                                    }
                                                }
                                            },
                                            enabled = zEnabled,
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.ArrowDownward,
                                                contentDescription = null,
                                                modifier = Modifier.size(ButtonDefaults.IconSize),
                                            )
                                            Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                            Text(downLabel)
                                        }
                                    }
                                    if (safetyHint != null) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Info,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = safetyHint,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (liveStatus != null && (liveStatus.ams.isNotEmpty() || liveStatus.vtTray.isNotEmpty())) {
                            item(key = "ams") {
                                val isRack = isRackPrinterModel(modelText)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SectionHeader(
                                        title = "AMS & external spool",
                                        trailing = if (canAmsDryingAction) {
                                            {
                                                TextButton(onClick = { showAmsDrying = true }) {
                                                    Text("Drying")
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                    liveStatus.ams.forEachIndexed { index, unit ->
                                        AmsUnitCard(
                                            unit = unit,
                                            position = index,
                                            status = liveStatus,
                                            onTrayClick = { amsId, trayId, isHt, amsType, _ ->
                                                activeSlotTarget = AmsSlotTarget(amsId, trayId, isHt, amsType)
                                            },
                                        )
                                    }
                                    if (liveStatus.vtTray.isNotEmpty()) {
                                        ExternalSpoolCard(
                                            trays = liveStatus.vtTray,
                                            status = liveStatus,
                                            isRack = isRack,
                                        )
                                    }
                                }
                            }
                        }

                        val showHaSection = canReadHa &&
                            (haSensors.isNotEmpty() || locationHaSensors.isNotEmpty() || haSelects.isNotEmpty())
                        if (showHaSection) {
                            item(key = "home_assistant") {
                                DetailSectionCard(
                                    title = "Home Assistant",
                                    trailing = if (canManageHaAction) {
                                        {
                                            TextButton(onClick = { showManageHa = true }) {
                                                Text("Manage")
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                ) {
                                    if (haSensors.isNotEmpty()) {
                                        HaSensorChipsRow(readings = haSensors)
                                    }
                                    if (locationHaSensors.isNotEmpty()) {
                                        LocationHaSensorChipsRow(
                                            readings = locationHaSensors,
                                            locationName = currentPrinter.location,
                                        )
                                    }
                                    if (haSelects.isNotEmpty()) {
                                        HaSelectChipsRow(
                                            selects = haSelects,
                                            pendingIds = pendingHaSelectIds,
                                            canControl = canControlHa,
                                            onSelectOption = ::chooseHaSelectOption,
                                        )
                                    }
                                }
                            }
                        }

                        val reading = plugReading
                        if (reading != null) {
                            item(key = "smart_plug") {
                                SmartPlugCard(
                                    reading = reading,
                                    busy = busyKey == "plug",
                                    enabled = reading.plug.canBeSwitched && busyKey == null,
                                    onToggle = {
                                        if (liveStatus?.isJobActive == true && reading.isOn == true) {
                                            showPlugConfirm = true
                                        } else {
                                            executePlugToggle(reading)
                                        }
                                    },
                                )
                            }
                        }

                        val notes = currentPrinter.notes?.trim()?.takeIf { it.isNotEmpty() }
                        if (notes != null) {
                            item(key = "notes") {
                                DetailSectionCard(title = "Notes") {
                                    Text(
                                        text = notes,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        item(key = "bottom_inset") {
                            Spacer(modifier = Modifier.navigationBarsPadding())
                        }
                    }
                }
            }
        }
    }

    if (showStopDialog && currentPrinter != null) {
        ConfirmDialog(
            title = "Stop print?",
            body = "Stop the active print on ${currentPrinter.name}? Progress cannot be resumed.",
            confirmLabel = "Stop",
            destructive = true,
            onConfirm = {
                showStopDialog = false
                runAction("stop", "Print stopped") {
                    session.printers.stop(printerId)
                }
            },
            onDismiss = { showStopDialog = false },
        )
    }

    val currentPlug = plugReading
    if (showPlugConfirm && currentPlug != null && currentPrinter != null) {
        val stateWord = if (liveStatus?.isPaused == true) "paused" else "printing"
        ConfirmDialog(
            title = "Turn off ${currentPlug.plug.name ?: "smart plug"}?",
            body = "${currentPrinter.name} is currently $stateWord. Cutting power will interrupt the print.",
            confirmLabel = "Turn off",
            destructive = true,
            onConfirm = {
                showPlugConfirm = false
                executePlugToggle(currentPlug)
            },
            onDismiss = { showPlugConfirm = false },
        )
    }

    val hmsConfirm = pendingHmsAction
    if (hmsConfirm != null) {
        val (error, action) = hmsConfirm
        val label = HmsActions.labelOrNull(action) ?: action
        ConfirmDialog(
            title = "$label?",
            body = "Send \"$label\" to the printer for fault ${error.displayCode}?",
            confirmLabel = label,
            destructive = action == HmsActions.STOP_ACTION,
            onConfirm = {
                pendingHmsAction = null
                val fullCode = error.fullCode
                if (!fullCode.isNullOrBlank()) {
                    runAction("hms_$action", "Sent: $label") {
                        session.printers.hmsAction(
                            printerId = printerId,
                            printErrorFullCode = fullCode,
                            action = action,
                            jobId = error.jobId,
                        )
                    }
                }
            },
            onDismiss = { pendingHmsAction = null },
        )
    }

    val activeTempDialog = tempDialog
    if (activeTempDialog != null) {
        TemperatureEditDialog(
            target = activeTempDialog,
            onDismiss = { tempDialog = null },
            onApply = { value ->
                tempDialog = null
                val msg = if (value == 0) {
                    "${activeTempDialog.title} turned off"
                } else {
                    "${activeTempDialog.title} set to $value°C"
                }
                runAction("temp_${activeTempDialog.title}", msg) {
                    activeTempDialog.apply(value)
                }
            },
        )
    }

    val activeFirmware = firmwareUpdate
    if (showFirmwareDialog && activeFirmware != null) {
        FirmwareUpdateDialog(
            info = activeFirmware,
            onDismiss = { showFirmwareDialog = false },
        )
    }

    if (showSkipObjects && currentPrinter != null) {
        SkipObjectsDialog(
            session = session,
            printerId = printerId,
            onDismiss = { showSkipObjects = false },
            onSkipped = { count ->
                showSkipObjects = false
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (count == 1) "Skipped 1 object" else "Skipped $count objects",
                    )
                }
            },
        )
    }

    if (showAmsDrying && currentPrinter != null) {
        AmsDryingDialog(
            session = session,
            printerId = printerId,
            status = liveStatus,
            canControl = canControl,
            onDismiss = { showAmsDrying = false },
            onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
        )
    }

    val slotTarget = activeSlotTarget
    if (slotTarget != null && currentPrinter != null) {
        val currentTray = liveStatus?.ams
            ?.withIndex()
            ?.firstOrNull { (it.value.id ?: it.index) == slotTarget.amsId }
            ?.let { (_, unit) ->
                resolveAmsTrays(unit).firstOrNull { it.first == slotTarget.trayId }?.second
            }
        AmsSlotActionDialog(
            session = session,
            printerId = printerId,
            amsId = slotTarget.amsId,
            trayId = slotTarget.trayId,
            canControl = canControl,
            canRfid = canRfid,
            onDismiss = { activeSlotTarget = null },
            onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
            status = liveStatus,
            isHt = slotTarget.isHt,
            amsType = slotTarget.amsType,
            tray = currentTray,
            canUpdatePreset = canEdit,
        )
    }

    if (showKProfiles && currentPrinter != null) {
        KProfilesDialog(
            session = session,
            printerId = printerId,
            status = liveStatus,
            onDismiss = { showKProfiles = false },
        )
    }

    if (showMotionDialog && currentPrinter != null) {
        MotionAndAirductDialog(
            session = session,
            printer = currentPrinter,
            status = liveStatus,
            canControl = canControl,
            onDismiss = { showMotionDialog = false },
            onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
        )
    }

    if (showHistory && currentPrinter != null) {
        PrinterHistoryDialog(
            session = session,
            printerId = printerId,
            status = liveStatus,
            onDismiss = { showHistory = false },
        )
    }

    if (showPlateDetection && currentPrinter != null) {
        PlateDetectionDialog(
            session = session,
            printer = currentPrinter,
            currentUser = currentUser,
            onDismiss = { showPlateDetection = false },
        )
    }

    if (showManageHa && currentPrinter != null) {
        ManageHomeAssistantDialog(
            session = session,
            printer = currentPrinter,
            currentUser = currentUser,
            onChanged = {
                haSensorsUnsupported = false
                haSelectsUnsupported = false
                haRefreshNonce++
            },
            onDismiss = { showManageHa = false },
        )
    }

    if (showEditSheet && currentPrinter != null) {
        EditPrinterSheet(
            session = session,
            printer = currentPrinter,
            onDismiss = { showEditSheet = false },
            onSaved = { updated ->
                printer = updated
                imageRevision++
                showEditSheet = false
                scope.launch {
                    snackbarHostState.showSnackbar("Saved ${updated.name}")
                    loadDetail(isRefresh = true)
                }
            },
            onImageUpdated = { updated ->
                printer = updated
                imageRevision++
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailHeaderCard(
    printer: Printer,
    status: PrinterStatus?,
    session: Session?,
    imageRevision: Int,
    hmsCatalog: HmsCatalog,
    is24Hour: Boolean,
    canClearPlate: Boolean,
    clearingPlate: Boolean,
    onClearPlate: () -> Unit,
    onOpenQueue: () -> Unit,
    firmwareUpdate: FirmwareUpdateInfo? = null,
    onOpenFirmwareUpdate: (() -> Unit)? = null,
) {
    val isPreview = LocalInspectionMode.current
    val context = LocalContext.current
    val previewLoader = remember(isPreview, context) {
        if (isPreview) ImageLoader.Builder(context).build() else null
    }
    val badge = printerStatusBadge(status, hmsCatalog::describe)
    val printTitle = activePrintTitle(status)
    val coverKey = status?.coverUrl ?: printTitle.orEmpty()
    val coverUrl = remember(session, isPreview, printer.id, coverKey, status?.isJobActive) {
        when {
            status?.isJobActive != true -> null
            session != null -> session.printers.coverUrl(printer.id).takeIf { it.isNotBlank() }
            isPreview -> status.coverUrl?.takeIf { it.isNotBlank() }
            else -> null
        }
    }
    var coverFailed by remember(coverUrl, coverKey) { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val activeLoader = session?.imageLoader ?: previewLoader
                if (coverUrl != null && !coverFailed && activeLoader != null) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = printTitle ?: printer.name,
                            imageLoader = activeLoader,
                            contentScale = ContentScale.Crop,
                            onError = { coverFailed = true },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else {
                    PrinterAvatar(
                        printer = printer,
                        session = session,
                        size = 72.dp,
                        cornerRadius = 14.dp,
                        imageRevision = imageRevision,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    StatusChip(label = badge.label, color = badge.color)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (status?.doorOpen == true) {
                            CompactTag(
                                label = "Door open",
                                containerColor = StatusAmber.copy(alpha = 0.2f),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        val wifi = status?.wifiSignal
                        if (wifi != null && status.connected) {
                            CompactTag(label = "$wifi dBm")
                        }
                        if (!printer.active) {
                            CompactTag(label = "Inactive")
                        }
                        if (firmwareUpdate?.updateAvailable == true && onOpenFirmwareUpdate != null) {
                            FirmwareUpdateBadge(
                                info = firmwareUpdate,
                                onClick = onOpenFirmwareUpdate,
                            )
                        }
                    }
                }
            }

            if (status != null && status.isJobActive) {
                val barColor = if (status.isPaused) StatusAmber else StatusGreen
                val etaText = formatRemainingAndEta(status, is24Hour)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = printTitle ?: "Printing",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (status.isPreparing) {
                        LinearProgressIndicator(
                            color = barColor,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(50)),
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { status.progressPercent / 100f },
                            color = barColor,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(50)),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        val left = buildString {
                            append("${status.progressPercent}%")
                            if (status.reportsLayers) {
                                append(" · Layer ${status.layerNum} / ${status.totalLayers}")
                            }
                        }
                        Text(
                            text = left,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (etaText != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = etaText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    val stage = status.stgCurName?.trim()?.takeIf { it.isNotEmpty() }
                    if (status.inNamedStage && stage != null) {
                        Text(
                            text = stage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val nextPause = status.nextPause
                    if (nextPause != null) {
                        val pauseText = if (nextPause.minutes != null && nextPause.minutes > 0) {
                            "Next pause at layer ${nextPause.layer} (~${DateTimeUtils.formatDurationSeconds(nextPause.minutes * 60L)})"
                        } else {
                            "Next pause at layer ${nextPause.layer}"
                        }
                        Text(
                            text = pauseText,
                            style = MaterialTheme.typography.bodySmall,
                            color = StatusAmber,
                        )
                    }
                }
            } else if (status == null || !status.connected) {
                Text(
                    text = "Printer is offline. Live telemetry and controls are unavailable.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (status?.awaitingPlateClear == true) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = StatusAmber.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.5f)),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = StatusAmber,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Build plate needs to be cleared",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (canClearPlate) {
                                FilledTonalButton(
                                    onClick = onClearPlate,
                                    enabled = !clearingPlate,
                                ) {
                                    if (clearingPlate) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.CheckCircleOutline,
                                            contentDescription = null,
                                            modifier = Modifier.size(ButtonDefaults.IconSize),
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                    Text("Clear plate")
                                }
                            }
                            TextButton(onClick = onOpenQueue) {
                                Text("Start next")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DetailSectionCard(
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionHeader(title = title, trailing = trailing)
            content()
        }
    }
}

@Composable
internal fun TemperatureTile(
    slot: TempSlot,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val curText = slot.current?.roundToInt()?.let { "$it°C" } ?: "—"
    val tgt = slot.target?.roundToInt()
    val targetText = when {
        tgt == null -> if (slot.editable) "Tap to set" else "Read-only"
        tgt <= 0 -> "Off"
        else -> "Target $tgt°C"
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = 1.dp,
            color = if (tgt != null && tgt > 0) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeviceThermostat,
                    contentDescription = null,
                    tint = if (tgt != null && tgt > 0) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = slot.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = curText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = targetText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemperatureEditDialog(
    target: TempEditTarget,
    onDismiss: () -> Unit,
    onApply: (Int) -> Unit,
) {
    var input by remember(target) {
        mutableStateOf(if (target.currentTarget > 0) target.currentTarget.toString() else "")
    }
    var validationError by remember(target) { mutableStateOf<String?>(null) }

    fun trySubmit(raw: String) {
        val parsed = raw.trim().toIntOrNull()
        if (parsed == null || parsed !in 0..target.maxTemp) {
            validationError = "Enter a temperature between 0 and ${target.maxTemp}°C."
            return
        }
        onApply(parsed)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set ${target.title.lowercase(Locale.US)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        validationError = null
                    },
                    label = { Text("Target (°C)") },
                    supportingText = {
                        Text(validationError ?: "Range: 0–${target.maxTemp}°C")
                    },
                    isError = validationError != null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (preset in target.presets) {
                        val label = if (preset == 0) "Off" else "$preset°C"
                        FilterChip(
                            selected = input.trim().toIntOrNull() == preset,
                            onClick = {
                                input = preset.toString()
                                validationError = null
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onApply(0) }) {
                    Text("Turn off")
                }
                Button(onClick = { trySubmit(input) }) {
                    Text("Set")
                }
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
internal fun FanControlRow(
    fan: FanSlot,
    enabled: Boolean,
    onCommit: (Int) -> Unit,
) {
    var draft by remember(fan.key) { mutableIntStateOf((fan.percent ?: 0).coerceIn(0, 100)) }
    var dragging by remember(fan.key) { mutableStateOf(false) }

    LaunchedEffect(fan.percent) {
        if (!dragging && fan.percent != null) {
            draft = fan.percent.coerceIn(0, 100)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = fan.label,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = if (fan.percent == null && !dragging) "—" else "$draft%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = draft.toFloat(),
            onValueChange = { raw ->
                dragging = true
                draft = ((raw / 10f).roundToInt() * 10).coerceIn(0, 100)
            },
            onValueChangeFinished = {
                dragging = false
                onCommit(draft)
            },
            valueRange = 0f..100f,
            steps = 9,
            enabled = enabled,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AmsUnitCard(
    unit: AmsUnit,
    position: Int,
    status: PrinterStatus,
    onTrayClick: ((amsId: Int, trayId: Int, isHt: Boolean, amsType: Int?, tray: AmsTray) -> Unit)? = null,
) {
    val amsId = unit.id ?: position
    val isHt = unit.isAmsHt == true ||
        unitAmsType(amsId, unit.amsType) == AmsType.N3S ||
        unit.trays.size == 1

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = unit.nameAt(position),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (unit.isDrying) {
                    val mins = unit.dryTime?.takeIf { it > 0 && !unit.dryCountdownStalled }
                    val dryLabel = if (mins != null) {
                        "Drying · ${DateTimeUtils.formatDurationSeconds(mins * 60L)}"
                    } else {
                        unit.dryStatusLabel ?: "Drying"
                    }
                    CompactTag(
                        label = dryLabel,
                        containerColor = StatusAmber.copy(alpha = 0.2f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                }
                val humidity = unit.humidity
                if (humidity != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WaterDrop,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "$humidity%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                val temp = unit.temp
                if (temp != null) {
                    Text(
                        text = "${temp.roundToInt()}°C",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for ((trayId, tray) in resolveAmsTrays(unit)) {
                    val globalId = FilamentMapping.globalTrayId(amsId, trayId, unit.amsType, isHt)
                    val active = isTrayActive(status, globalId, tray)
                    val pillModifier = Modifier
                        .then(
                            if (active) {
                                Modifier.border(
                                    width = 1.5.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = RoundedCornerShape(10.dp),
                                )
                            } else {
                                Modifier
                            },
                        )
                        .clip(RoundedCornerShape(10.dp))
                        .then(
                            if (onTrayClick != null) {
                                Modifier.clickable { onTrayClick(amsId, trayId, isHt, unit.amsType, tray) }
                            } else {
                                Modifier
                            },
                        )
                    AmsTrayPill(
                        label = formatSlotLabel(amsId, trayId, isHt, unit.amsType),
                        colorHex = if (tray.isEmpty) null else tray.trayColor,
                        material = if (tray.isEmpty) null else tray.materialLabel,
                        remainPct = if (tray.isEmpty) null else tray.remain,
                        modifier = pillModifier,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExternalSpoolCard(
    trays: List<AmsTray>,
    status: PrinterStatus,
    isRack: Boolean,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (trays.size > 1) "External spools" else "External spool",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (tray in trays) {
                    val globalId = tray.id ?: EXTERNAL_TRAY_ID_BASE
                    val active = isTrayActive(status, globalId, tray)
                    val pillModifier = if (active) {
                        Modifier.border(
                            width = 1.5.dp,
                            color = MaterialTheme.colorScheme.primary,
                            shape = RoundedCornerShape(10.dp),
                        )
                    } else {
                        Modifier
                    }
                    AmsTrayPill(
                        label = externalTrayLabel(tray, trays.size, isRack),
                        colorHex = if (tray.isEmpty) null else tray.trayColor,
                        material = if (tray.isEmpty) "Empty" else tray.materialLabel,
                        remainPct = if (tray.isEmpty) null else tray.remain,
                        modifier = pillModifier,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HmsFaultCard(
    error: HmsError,
    hmsCatalog: HmsCatalog,
    canExecute: Boolean,
    onExecuteAction: (String) -> Unit,
) {
    var expanded by remember(error.dedupKey) { mutableStateOf(false) }
    val description = remember(error, hmsCatalog) { hmsCatalog.describe(error) }
    val title = hmsLabel(error, description) ?: error.displayCode
    val actions = remember(error.actions) { HmsActions.renderable(error.actions) }
    val (severityLabel, severityColor) = when (error.level) {
        1 -> "Error" to MaterialTheme.colorScheme.error
        2 -> "Warning" to StatusAmber
        3 -> "Notice" to StatusBlue
        4 -> "Info" to MaterialTheme.colorScheme.primary
        else -> "Fault" to MaterialTheme.colorScheme.outline
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, severityColor.copy(alpha = 0.5f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = severityColor,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(18.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CompactTag(
                            label = severityLabel,
                            containerColor = severityColor.copy(alpha = 0.18f),
                            contentColor = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = error.displayCode,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = if (expanded) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                if (!description.isNullOrBlank() && description.trim() != title.trim()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val module = error.module?.trim()?.takeIf { it.isNotEmpty() }
                if (module != null) {
                    Text(
                        text = "Module: $module",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (actions.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (action in actions) {
                            val label = HmsActions.labelOrNull(action) ?: continue
                            val actionEnabled = canExecute && !error.fullCode.isNullOrBlank()
                            if (HmsActions.isResume(action)) {
                                FilledTonalButton(
                                    onClick = { onExecuteAction(action) },
                                    enabled = actionEnabled,
                                ) {
                                    Text(label)
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { onExecuteAction(action) },
                                    enabled = actionEnabled,
                                ) {
                                    Text(label)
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
internal fun SmartPlugCard(
    reading: SmartPlugReading,
    busy: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val plug = reading.plug
    val status = reading.status
    val isOn = reading.isOn
    val powerText = formatPowerWatts(status?.effectivePowerW)
    val todayKwh = status?.energy?.today
    val (stateLabel, stateColor) = when {
        status != null && !status.reachable -> "Unreachable" to MaterialTheme.colorScheme.error
        isOn == true -> "On" to StatusGreen
        isOn == false -> "Off" to MaterialTheme.colorScheme.outline
        else -> "Unknown" to MaterialTheme.colorScheme.outline
    }

    DetailSectionCard(title = "Smart plug") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = plug.name ?: status?.deviceName ?: "Smart plug",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    StatusChip(label = stateLabel, color = stateColor)
                }
                val metrics = buildList {
                    if (powerText != null) add(powerText)
                    if (todayKwh != null) add(String.format(Locale.US, "%.2f kWh today", todayKwh))
                    if (plug.isMonitorOnly) add("Monitor only")
                }.joinToString(" · ")
                if (metrics.isNotEmpty()) {
                    Text(
                        text = metrics,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (plug.canBeSwitched) {
                FilledTonalButton(
                    onClick = onToggle,
                    enabled = enabled,
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.PowerSettingsNew,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                    }
                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                    Text(
                        when (isOn) {
                            true -> "Turn off"
                            false -> "Turn on"
                            null -> "Toggle"
                        },
                    )
                }
            }
        }
    }
}
