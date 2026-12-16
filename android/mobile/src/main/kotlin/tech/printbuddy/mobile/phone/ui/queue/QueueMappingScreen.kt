package tech.printbuddy.mobile.phone.ui.queue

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.ColorNameCatalog
import tech.printbuddy.mobile.phone.data.model.FilamentComparison
import tech.printbuddy.mobile.phone.data.model.FilamentMapping
import tech.printbuddy.mobile.phone.data.model.FilamentMatch
import tech.printbuddy.mobile.phone.data.model.FilamentRequirement
import tech.printbuddy.mobile.phone.data.model.LoadedFilament
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.QueueItem
import tech.printbuddy.mobile.phone.data.model.amsUnitName
import tech.printbuddy.mobile.phone.data.model.isRackPrinterModel
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.repo.SlotInventory
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.FilamentSwatch
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.SectionHeader
import tech.printbuddy.mobile.phone.ui.common.StatusChip

private const val AMS_REREAD_WAIT_MS = 1_500L

private data class MappingSnapshot(
    val item: QueueItem,
    val printers: List<Printer>,
    val requirements: List<FilamentRequirement>,
    val status: PrinterStatus?,
    val slotInventory: SlotInventory,
    val preferLowest: Boolean,
    val colorCatalog: ColorNameCatalog,
    val filamentNames: Map<String, String>,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueMappingScreen(
    session: Session,
    itemId: Int,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val wsStatuses by session.ws.statuses.collectAsStateWithLifecycle()

    var queueItem by remember { mutableStateOf<QueueItem?>(null) }
    var printers by remember { mutableStateOf<List<Printer>>(emptyList()) }
    var requirements by remember { mutableStateOf<List<FilamentRequirement>>(emptyList()) }
    var restStatus by remember { mutableStateOf<PrinterStatus?>(null) }
    var slotInventory by remember { mutableStateOf(SlotInventory.EMPTY) }
    var preferLowest by remember { mutableStateOf(false) }
    var colorCatalog by remember { mutableStateOf(ColorNameCatalog.EMPTY) }
    var filamentNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var manualPicks by remember { mutableStateOf<Map<Int, Int>>(emptyMap()) }

    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isRereading by remember { mutableStateOf(false) }
    var isAssigning by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var activePickerSlotId by remember { mutableStateOf<Int?>(null) }
    var showPrinterDialog by remember { mutableStateOf(false) }
    var showMismatchConfirm by remember { mutableStateOf(false) }

    val assignedPrinterId = queueItem?.printerId
    val assignedPrinter = remember(printers, assignedPrinterId) {
        assignedPrinterId?.let { id -> printers.firstOrNull { it.id == id } }
    }
    val liveStatus = remember(assignedPrinterId, wsStatuses, restStatus) {
        if (assignedPrinterId == null) null else wsStatuses[assignedPrinterId] ?: restStatus
    }
    val isRack = remember(assignedPrinter) { isRackPrinterModel(assignedPrinter?.model) }
    val loadedFilaments = remember(liveStatus) { FilamentMapping.buildLoadedFilaments(liveStatus) }
    val comparisons = remember(requirements, loadedFilaments, manualPicks, slotInventory, preferLowest) {
        FilamentMapping.compare(
            requirements = requirements,
            loaded = loadedFilaments,
            manual = manualPicks,
            inventoryGrams = slotInventory.grams,
            preferLowest = preferLowest,
        )
    }

    fun showMessage(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    suspend fun loadData(preserveManualPicks: Boolean, initial: Boolean = false) {
        if (initial) isLoading = true else isRefreshing = true
        try {
            val snapshot = withContext(Dispatchers.IO) {
                coroutineScope {
                    val itemDeferred = async { session.queue.getItem(itemId) }
                    val printersDeferred = async {
                        try {
                            session.printers.list()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.isAuthError || e.isEdgeAccessError) throw e
                            emptyList()
                        }
                    }
                    val item = itemDeferred.await()
                    val fetchedPrinters = printersDeferred.await()
                    val plateId = item.plateId ?: 1
                    val reqsDeferred = async {
                        when {
                            item.archiveId != null -> session.queue.getFilamentRequirements(
                                id = item.archiveId,
                                isArchive = true,
                                plateId = plateId,
                                fullSlots = true,
                            )
                            item.libraryFileId != null -> session.queue.getFilamentRequirements(
                                id = item.libraryFileId,
                                isArchive = false,
                                plateId = plateId,
                                fullSlots = true,
                            )
                            else -> emptyList()
                        }
                    }
                    val pid = item.printerId
                    val statusDeferred = async {
                        if (pid == null) null else session.printers.getStatusOrNull(pid)
                    }
                    val remainDeferred = async {
                        if (pid == null) SlotInventory.EMPTY else session.printers.getInventoryRemain(pid)
                    }
                    val settingsDeferred = async {
                        try {
                            session.extras.getSettings().preferLowestFilament
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.isUnauthorized || e.isEdgeAccessError) throw e
                            false
                        }
                    }
                    val colorsDeferred = async {
                        try {
                            session.inventory.getColorNameCatalog()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.isUnauthorized || e.isEdgeAccessError) throw e
                            ColorNameCatalog.EMPTY
                        }
                    }

                    val reqs = reqsDeferred.await()
                    val trayIdxIds = reqs.mapNotNull { it.trayInfoIdx }.toSet()
                    val names = if (trayIdxIds.isEmpty()) {
                        emptyMap()
                    } else {
                        try {
                            session.inventory.getCloudFilamentNames(trayIdxIds)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.isUnauthorized || e.isEdgeAccessError) throw e
                            emptyMap()
                        }
                    }

                    MappingSnapshot(
                        item = item,
                        printers = fetchedPrinters,
                        requirements = reqs,
                        status = statusDeferred.await(),
                        slotInventory = remainDeferred.await(),
                        preferLowest = settingsDeferred.await(),
                        colorCatalog = colorsDeferred.await(),
                        filamentNames = names,
                    )
                }
            }
            snapshot.status?.let(session.ws::seedStatus)
            queueItem = snapshot.item
            if (snapshot.printers.isNotEmpty() || printers.isEmpty()) {
                printers = snapshot.printers
            }
            requirements = snapshot.requirements
            restStatus = snapshot.status
            slotInventory = snapshot.slotInventory
            preferLowest = snapshot.preferLowest
            colorCatalog = snapshot.colorCatalog
            filamentNames = snapshot.filamentNames
            if (!preserveManualPicks) {
                manualPicks = FilamentMapping.manualPicksFrom(snapshot.item.amsMapping)
            }
            errorMessage = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = queueFormatError(e, "Failed to load filament mapping")
            if (queueItem == null) errorMessage = msg else showMessage(msg)
        } finally {
            isLoading = false
            isRefreshing = false
        }
    }

    LaunchedEffect(session, itemId) {
        loadData(preserveManualPicks = false, initial = true)
    }

    fun assignPrinter(printerId: Int) {
        val current = queueItem ?: return
        if (isAssigning || current.printerId == printerId) return
        scope.launch {
            isAssigning = true
            try {
                withContext(Dispatchers.IO) {
                    session.queue.assignPrinter(current.id, printerId)
                }
                manualPicks = emptyMap()
                loadData(preserveManualPicks = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(queueFormatError(e, "Failed to assign printer"))
            } finally {
                isAssigning = false
            }
        }
    }

    fun rereadAllAms() {
        val pid = assignedPrinterId ?: return
        if (isRereading) return
        scope.launch {
            isRereading = true
            try {
                withContext(Dispatchers.IO) {
                    session.printers.refreshStatus(pid)
                }
                delay(AMS_REREAD_WAIT_MS)
                val (status, remain) = withContext(Dispatchers.IO) {
                    coroutineScope {
                        val s = async { session.printers.getStatusOrNull(pid) }
                        val r = async { session.printers.getInventoryRemain(pid) }
                        s.await() to r.await()
                    }
                }
                if (status != null) {
                    session.ws.seedStatus(status)
                    restStatus = status
                }
                slotInventory = remain
                showMessage("AMS status refreshed")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(queueFormatError(e, "Failed to refresh AMS"))
            } finally {
                isRereading = false
            }
        }
    }

    fun rereadSingleSlot(tray: LoadedFilament) {
        val pid = assignedPrinterId ?: return
        if (tray.isExternal) return
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    session.printers.rereadAms(pid, tray.amsId, tray.trayId)
                }
                showMessage("Requested RFID re-read for ${FilamentMapping.slotLabel(tray, isRack)}")
                delay(AMS_REREAD_WAIT_MS)
                val status = withContext(Dispatchers.IO) { session.printers.getStatusOrNull(pid) }
                if (status != null) {
                    session.ws.seedStatus(status)
                    restStatus = status
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(queueFormatError(e, "Failed to re-read slot"))
            }
        }
    }

    fun saveMapping() {
        val current = queueItem ?: return
        if (isSaving || current.isCrossModel) return
        val mapping = FilamentMapping.buildAmsMapping(comparisons)
        scope.launch {
            isSaving = true
            try {
                withContext(Dispatchers.IO) {
                    session.queue.updateFilamentMapping(current.id, mapping)
                }
                onBack()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(queueFormatError(e, "Failed to save filament mapping"))
            } finally {
                isSaving = false
            }
        }
    }

    fun saveAndStart() {
        val current = queueItem ?: return
        val pid = assignedPrinterId ?: return
        if (isSaving || current.isCrossModel) return
        val mapping = FilamentMapping.buildAmsMapping(comparisons)
        scope.launch {
            isSaving = true
            try {
                withContext(Dispatchers.IO) {
                    session.queue.startOnPrinter(current, pid, amsMapping = mapping)
                }
                onBack()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isRouteAbsent) {
                    showMessage("Starting queued jobs is not supported by this server")
                } else {
                    showMessage(queueFormatError(e, "Failed to save and start"))
                }
            } catch (e: Exception) {
                showMessage(queueFormatError(e, "Failed to save and start"))
            } finally {
                isSaving = false
            }
        }
    }

    val currentItem = queueItem

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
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
                title = { Text(text = "Filament mapping") },
                actions = {
                    IconButton(
                        onClick = { scope.launch { loadData(preserveManualPicks = true) } },
                        enabled = !isLoading && !isRefreshing,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (currentItem != null && !currentItem.isCrossModel && assignedPrinterId != null) {
                Surface(tonalElevation = 3.dp) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedButton(
                                onClick = { saveMapping() },
                                enabled = !isSaving && comparisons.isNotEmpty() && currentItem.isWaiting,
                                modifier = Modifier.weight(1f),
                            ) {
                                if (isSaving) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Save,
                                        contentDescription = null,
                                        modifier = Modifier.size(ButtonDefaults.IconSize),
                                    )
                                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                    Text(text = "Save mapping", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            Button(
                                onClick = {
                                    val hasMismatch = comparisons.any { it.status == FilamentMatch.MISMATCH }
                                    if (hasMismatch) showMismatchConfirm = true else saveAndStart()
                                },
                                enabled = !isSaving && currentItem.isWaiting,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                Text(text = "Save & start", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                isLoading -> LoadingState(message = "Loading filament mapping…")
                errorMessage != null && currentItem == null -> ErrorState(
                    message = errorMessage.orEmpty(),
                    onRetry = { scope.launch { loadData(preserveManualPicks = false, initial = true) } },
                )
                currentItem == null -> EmptyState(
                    icon = Icons.Rounded.Palette,
                    title = "Queue item not found",
                    actionLabel = "Back",
                    onAction = onBack,
                )
                currentItem.isCrossModel -> EmptyState(
                    icon = Icons.Rounded.Palette,
                    title = "Automatic mapping only",
                    subtitle = "Cross-model jobs choose their variant and filaments automatically when dispatched.",
                    actionLabel = "Back",
                    onAction = onBack,
                )
                else -> {
                    val compatible = FilamentMapping.isGcodeCompatible(
                        currentItem.slicedForModel,
                        assignedPrinter?.model,
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item(key = "job-summary") {
                            JobSummaryCard(
                                item = currentItem,
                                assignedPrinter = assignedPrinter,
                                isAssigning = isAssigning,
                                canChangePrinter = currentItem.isWaiting && printers.isNotEmpty(),
                                onChangePrinter = { showPrinterDialog = true },
                            )
                        }

                        if (assignedPrinterId == null) {
                            item(key = "unassigned-hint") {
                                UnassignedPrinterCard(
                                    item = currentItem,
                                    printers = printers,
                                    isAssigning = isAssigning,
                                    onSelectPrinter = ::assignPrinter,
                                )
                            }
                            if (requirements.isNotEmpty()) {
                                item(key = "req-preview-header") {
                                    SectionHeader(title = "Required filaments")
                                }
                                itemsIndexed(
                                    items = requirements.filter { it.usedInPlate },
                                    key = { index, req -> "req-preview-${req.slotId}-$index" },
                                ) { _, req ->
                                    RequiredOnlyRow(
                                        requirement = req,
                                        filamentNames = filamentNames,
                                        colorCatalog = colorCatalog,
                                    )
                                }
                            }
                        } else {
                            if (!compatible) {
                                item(key = "compat-warning") {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.errorContainer,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.WarningAmber,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                            Text(
                                                text = "Sliced for ${currentItem.slicedForModel}, assigned to ${assignedPrinter?.model ?: "different model"}.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                        }
                                    }
                                }
                            }

                            item(key = "utility-actions") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            manualPicks = emptyMap()
                                            showMessage("Applied auto-match")
                                        },
                                        enabled = comparisons.isNotEmpty(),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoFixHigh,
                                            contentDescription = null,
                                            modifier = Modifier.size(ButtonDefaults.IconSize),
                                        )
                                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                        Text(text = "Auto-match", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = { rereadAllAms() },
                                        enabled = !isRereading,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        if (isRereading) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Sync,
                                                contentDescription = null,
                                                modifier = Modifier.size(ButtonDefaults.IconSize),
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                        Text(text = "Re-read AMS", maxLines = 1)
                                    }
                                }
                            }

                            if (comparisons.isEmpty()) {
                                item(key = "no-requirements") {
                                    EmptyState(
                                        icon = Icons.Rounded.Palette,
                                        title = "No filament requirements",
                                        subtitle = "This job did not report filament slots. You can start it directly using the printer's loaded spool.",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 24.dp),
                                    )
                                }
                            } else {
                                item(key = "slots-header") {
                                    SectionHeader(
                                        title = "Required slots (${comparisons.size})",
                                        trailing = {
                                            Text(
                                                text = "${loadedFilaments.size} loaded",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        },
                                    )
                                }
                                itemsIndexed(
                                    items = comparisons,
                                    key = { index, c -> "slot-${c.requirement.slotId}-$index" },
                                ) { _, comparison ->
                                    FilamentSlotMappingCard(
                                        comparison = comparison,
                                        isRack = isRack,
                                        slotInventory = slotInventory,
                                        filamentNames = filamentNames,
                                        colorCatalog = colorCatalog,
                                        enabled = currentItem.isWaiting && !isSaving,
                                        onSelectTray = { activePickerSlotId = comparison.requirement.slotId },
                                    )
                                }
                            }
                        }

                        if (assignedPrinterId == null) {
                            item(key = "bottom-nav-spacer") {
                                Spacer(modifier = Modifier.navigationBarsPadding())
                            }
                        }
                    }
                }
            }
        }
    }

    val pickerComparison = activePickerSlotId?.let { slotId ->
        comparisons.firstOrNull { it.requirement.slotId == slotId }
    }
    if (pickerComparison != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { activePickerSlotId = null },
            sheetState = sheetState,
        ) {
            TrayPickerSheetContent(
                comparison = pickerComparison,
                loadedFilaments = loadedFilaments,
                isRack = isRack,
                slotInventory = slotInventory,
                colorCatalog = colorCatalog,
                onPickAuto = {
                    manualPicks = manualPicks - pickerComparison.requirement.slotId
                    activePickerSlotId = null
                },
                onPickTray = { tray ->
                    manualPicks = manualPicks + (pickerComparison.requirement.slotId to tray.globalTrayId)
                    activePickerSlotId = null
                },
                onRereadSlot = ::rereadSingleSlot,
            )
        }
    }

    if (showPrinterDialog && currentItem != null) {
        AlertDialog(
            onDismissRequest = { showPrinterDialog = false },
            title = { Text(text = "Assign printer") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    printers.forEach { printer ->
                        val compat = FilamentMapping.isGcodeCompatible(currentItem.slicedForModel, printer.model)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    showPrinterDialog = false
                                    assignPrinter(printer.id)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = printer.id == assignedPrinterId,
                                onClick = {
                                    showPrinterDialog = false
                                    assignPrinter(printer.id)
                                },
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(text = printer.name, style = MaterialTheme.typography.bodyMedium)
                                val sub = buildList {
                                    printer.model?.takeIf { it.isNotBlank() }?.let(::add)
                                    if (!compat) add("Different model")
                                }.joinToString(" · ")
                                if (sub.isNotEmpty()) {
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (compat) {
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
            },
            confirmButton = {
                TextButton(onClick = { showPrinterDialog = false }) {
                    Text(text = "Close")
                }
            },
        )
    }

    if (showMismatchConfirm) {
        ConfirmDialog(
            title = "Filament mismatch",
            body = "One or more required slots do not match the selected loaded trays. Start anyway?",
            confirmLabel = "Start",
            destructive = false,
            onConfirm = {
                showMismatchConfirm = false
                saveAndStart()
            },
            onDismiss = { showMismatchConfirm = false },
        )
    }
}

@Composable
private fun JobSummaryCard(
    item: QueueItem,
    assignedPrinter: Printer?,
    isAssigning: Boolean,
    canChangePrinter: Boolean,
    onChangePrinter: () -> Unit,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = buildList {
                item.plateId?.let { add("Plate $it") }
                item.slicedForModel?.takeIf { it.isNotBlank() }?.let { add("Sliced for $it") }
                item.filamentUsedGrams?.let { add(queueFormatGrams(it)) }
            }.joinToString(" · ")
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.printerId != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Print,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = assignedPrinter?.let { p ->
                            if (p.model.isNullOrBlank()) p.name else "${p.name} · ${p.model}"
                        } ?: item.printerName ?: "Printer #${item.printerId}",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isAssigning) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else if (canChangePrinter) {
                        TextButton(onClick = onChangePrinter) {
                            Text(text = "Change")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnassignedPrinterCard(
    item: QueueItem,
    printers: List<Printer>,
    isAssigning: Boolean,
    onSelectPrinter: (Int) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Print,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "Assign a printer first",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = "This job is not assigned to a specific printer yet. Choose a printer to inspect its loaded AMS, HT, and external spools.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isAssigning) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            } else if (printers.isEmpty()) {
                Text(
                    text = "No printers available.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                printers.forEach { printer ->
                    val compatible = FilamentMapping.isGcodeCompatible(item.slicedForModel, printer.model)
                    OutlinedCard(
                        onClick = { onSelectPrinter(printer.id) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = printer.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                )
                                printer.model?.takeIf { it.isNotBlank() }?.let { model ->
                                    Text(
                                        text = model,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (!compatible) {
                                StatusChip(label = "Different model", color = QUEUE_COLOR_WARNING)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RequiredOnlyRow(
    requirement: FilamentRequirement,
    filamentNames: Map<String, String>,
    colorCatalog: ColorNameCatalog,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FilamentSwatch(hex = requirement.color, size = 24.dp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Slot ${requirement.slotId} · ${requirementLabel(requirement, filamentNames)}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                val colorName = colorCatalog.nameOf(requirement.color, requirement.type)
                    ?: FilamentMapping.normalizeHex(requirement.color).takeIf { it.isNotEmpty() }
                val meta = buildList {
                    colorName?.let(::add)
                    requirement.usedGrams?.let { add(queueFormatGrams(it)) }
                }.joinToString(" · ")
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

@Composable
private fun FilamentSlotMappingCard(
    comparison: FilamentComparison,
    isRack: Boolean,
    slotInventory: SlotInventory,
    filamentNames: Map<String, String>,
    colorCatalog: ColorNameCatalog,
    enabled: Boolean,
    onSelectTray: () -> Unit,
) {
    val req = comparison.requirement
    val loaded = comparison.loaded
    val colorScheme = MaterialTheme.colorScheme
    val (statusLabel, statusColor) = when (comparison.status) {
        FilamentMatch.MATCH -> "Match" to QUEUE_COLOR_SUCCESS
        FilamentMatch.TYPE_ONLY -> "Color differs" to QUEUE_COLOR_WARNING
        FilamentMatch.MISMATCH -> "Mismatch" to colorScheme.error
    }

    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilamentSwatch(hex = req.color, size = 26.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Slot ${req.slotId} · ${requirementLabel(req, filamentNames)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val colorText = colorCatalog.nameOf(req.color, req.type)
                        ?: FilamentMapping.normalizeHex(req.color).takeIf { it.isNotEmpty() }
                    val sub = buildList {
                        colorText?.let(::add)
                        req.usedGrams?.let { add(queueFormatGrams(it)) }
                        if (comparison.isManual) add("Manual")
                    }.joinToString(" · ")
                    if (sub.isNotEmpty()) {
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                StatusChip(label = statusLabel, color = statusColor)
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = enabled, onClick = onSelectTray),
                shape = RoundedCornerShape(10.dp),
                color = colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (loaded != null) {
                        FilamentSwatch(hex = loaded.color, size = 20.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            val slotLabel = FilamentMapping.slotLabel(loaded, isRack)
                            val material = loaded.traySubBrands.ifBlank { loaded.type }
                            Text(
                                text = "$slotLabel · $material",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val trayMeta = buildTrayMeta(loaded, slotInventory, colorCatalog)
                            if (trayMeta.isNotEmpty()) {
                                Text(
                                    text = trayMeta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Select loaded tray",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Choose tray",
                        tint = colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun TrayPickerSheetContent(
    comparison: FilamentComparison,
    loadedFilaments: List<LoadedFilament>,
    isRack: Boolean,
    slotInventory: SlotInventory,
    colorCatalog: ColorNameCatalog,
    onPickAuto: () -> Unit,
    onPickTray: (LoadedFilament) -> Unit,
    onRereadSlot: (LoadedFilament) -> Unit,
) {
    val req = comparison.requirement
    val grouped = remember(loadedFilaments) {
        loadedFilaments.groupBy { tray ->
            if (tray.isExternal) "External" else amsUnitName(tray.amsId, tray.amsType)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Slot ${req.slotId}: ${req.type ?: "Filament"}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            item(key = "pick-auto") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onPickAuto),
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Auto-match",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (!comparison.isManual) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            if (loadedFilaments.isEmpty()) {
                item(key = "no-loaded-trays") {
                    Text(
                        text = "No loaded spools reported by this printer. Try Re-read AMS.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            } else {
                grouped.forEach { (unitLabel, trays) ->
                    item(key = "unit-$unitLabel") {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = unitLabel,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                    itemsIndexed(
                        items = trays,
                        key = { index, tray -> "tray-$unitLabel-${tray.globalTrayId}-$index" },
                    ) { _, tray ->
                        val selected = comparison.isManual && comparison.loaded?.globalTrayId == tray.globalTrayId
                        val match = when {
                            !tray.type.equals(req.type, ignoreCase = true) -> FilamentMatch.MISMATCH
                            FilamentMapping.colorsEqual(tray.color, req.color) -> FilamentMatch.MATCH
                            else -> FilamentMatch.TYPE_ONLY
                        }
                        val (matchLabel, matchColor) = when (match) {
                            FilamentMatch.MATCH -> "Match" to QUEUE_COLOR_SUCCESS
                            FilamentMatch.TYPE_ONLY -> "Color" to QUEUE_COLOR_WARNING
                            FilamentMatch.MISMATCH -> "Type" to MaterialTheme.colorScheme.error
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPickTray(tray) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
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
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                FilamentSwatch(hex = tray.color, size = 22.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    val label = FilamentMapping.slotLabel(tray, isRack)
                                    val material = tray.traySubBrands.ifBlank { tray.type }
                                    Text(
                                        text = "$label · $material",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val meta = buildTrayMeta(tray, slotInventory, colorCatalog)
                                    if (meta.isNotEmpty()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                StatusChip(label = matchLabel, color = matchColor)
                                if (!tray.isExternal) {
                                    IconButton(
                                        onClick = { onRereadSlot(tray) },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Refresh,
                                            contentDescription = "Re-read RFID",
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
    }
}

private fun requirementLabel(
    requirement: FilamentRequirement,
    filamentNames: Map<String, String>,
): String {
    val cloudName = requirement.trayInfoIdx?.let { filamentNames[it] }?.takeIf { it.isNotBlank() }
    return cloudName ?: requirement.type?.takeIf { it.isNotBlank() } ?: "Unknown"
}

private fun buildTrayMeta(
    tray: LoadedFilament,
    slotInventory: SlotInventory,
    colorCatalog: ColorNameCatalog,
): String {
    val spool = slotInventory.spools[tray.globalTrayId]
    val grams = slotInventory.grams[tray.globalTrayId]
    return buildList {
        spool?.name?.takeIf { it.isNotBlank() }?.let(::add)
        val colorName = spool?.colorName
            ?: colorCatalog.nameOf(tray.color, tray.type)
            ?: FilamentMapping.normalizeHex(tray.color).takeIf { it.isNotEmpty() }
        colorName?.let(::add)
        when {
            grams != null -> add(queueFormatGrams(grams))
            tray.remain in 0..100 -> add("${tray.remain}%")
        }
    }.joinToString(" · ")
}
