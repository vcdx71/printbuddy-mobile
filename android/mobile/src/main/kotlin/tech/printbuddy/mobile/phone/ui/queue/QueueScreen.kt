package tech.printbuddy.mobile.phone.ui.queue

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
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
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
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
import tech.printbuddy.mobile.phone.data.model.FilamentMapping
import tech.printbuddy.mobile.phone.data.model.GateBlockedModel
import tech.printbuddy.mobile.phone.data.model.GateBlockedPrinter
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.QueueItem
import tech.printbuddy.mobile.phone.data.model.QueueItemStatusKind
import tech.printbuddy.mobile.phone.data.model.QueueRemoval
import tech.printbuddy.mobile.phone.data.model.QueueUpdateRequest
import tech.printbuddy.mobile.phone.data.model.asBoolOrNull
import tech.printbuddy.mobile.phone.data.model.asNonBlankString
import tech.printbuddy.mobile.phone.data.model.queueRemovalFor
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.WsEvent
import tech.printbuddy.mobile.phone.data.repo.QueueResumeGates
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.FilamentSwatch
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import tech.printbuddy.mobile.phone.ui.common.parseFilamentColor

private const val HISTORY_PAGE_SIZE = 30
private const val WS_REFRESH_DEBOUNCE_MS = 500L
internal val QUEUE_COLOR_SUCCESS = Color(0xFF00AE42)
internal val QUEUE_COLOR_WARNING = Color(0xFFF59E0B)

private sealed interface PendingQueueConfirm {
    data class Cancel(val item: QueueItem) : PendingQueueConfirm
    data class Stop(val item: QueueItem, val abandoned: Boolean) : PendingQueueConfirm
    data class DeleteActive(val item: QueueItem) : PendingQueueConfirm
    data class DeleteHistory(val item: QueueItem) : PendingQueueConfirm
    data object ClearHistory : PendingQueueConfirm
}

private sealed interface AssignmentTarget {
    data object Unassigned : AssignmentTarget
    data class SpecificPrinter(val printerId: Int) : AssignmentTarget
    data class AnyModel(val model: String) : AssignmentTarget
}

private data class ActiveQueueSnapshot(
    val items: List<QueueItem>,
    val printers: List<Printer>?,
    val gates: QueueResumeGates,
    val recentArchives: List<ArchiveItem>?,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueScreen(
    session: Session,
    currentUser: CurrentUser?,
    onOpenDrawer: () -> Unit,
    onOpenMapping: (Int) -> Unit,
    onOpenPrinter: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val authMode = session.profile.authMode

    val canResume = remember(currentUser, authMode) {
        currentUser == null || currentUser.can(Permissions.QUEUE_UPDATE_ALL, authMode)
    }
    val canClearPlate = remember(currentUser, authMode) {
        currentUser == null || currentUser.can(Permissions.PRINTERS_CLEAR_PLATE, authMode)
    }
    val canCreate = remember(currentUser, authMode) {
        currentUser == null || currentUser.can(Permissions.QUEUE_CREATE, authMode)
    }
    val canClearHistory = remember(currentUser, authMode) {
        currentUser == null || currentUser.can(Permissions.QUEUE_DELETE_ALL, authMode)
    }

    val wsStatuses by session.ws.statuses.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }

    // Active tab state
    var activeItems by remember { mutableStateOf<List<QueueItem>>(emptyList()) }
    var printers by remember { mutableStateOf<List<Printer>>(emptyList()) }
    var resumeGates by remember { mutableStateOf(QueueResumeGates()) }
    var activeLoading by remember { mutableStateOf(true) }
    var activeRefreshing by remember { mutableStateOf(false) }
    var activeError by remember { mutableStateOf<String?>(null) }
    var activeLoadedOnce by remember { mutableStateOf(false) }
    var activeLoadGen by remember(session) { mutableIntStateOf(0) }
    var activeLoadsInFlight by remember(session) { mutableIntStateOf(0) }
    var wsTrailingRefreshPending by remember(session) { mutableStateOf(false) }

    // History tab state
    var historyItems by remember { mutableStateOf<List<QueueItem>>(emptyList()) }
    var historyTotal by remember { mutableIntStateOf(0) }
    var historyOffset by remember { mutableIntStateOf(0) }
    var historyHasMore by remember { mutableStateOf(false) }
    var historyLoading by remember { mutableStateOf(false) }
    var historyRefreshing by remember { mutableStateOf(false) }
    var historyLoadingMore by remember { mutableStateOf(false) }
    var historyError by remember { mutableStateOf<String?>(null) }
    var historyLoadedOnce by remember { mutableStateOf(false) }

    // Mutation & capability latches
    var busyItemIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var busyGateKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isReordering by remember { mutableStateOf(false) }
    var isClearingHistory by remember { mutableStateOf(false) }
    var duplicateSupported by remember(session) { mutableStateOf(true) }
    var startNowSupported by remember(session) { mutableStateOf(true) }

    // Dialog state
    var pendingConfirm by remember { mutableStateOf<PendingQueueConfirm?>(null) }
    var editingItem by remember { mutableStateOf<QueueItem?>(null) }
    var startPickerItem by remember { mutableStateOf<QueueItem?>(null) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var showEnqueueDialog by remember { mutableStateOf(false) }
    var showCrossModelDialog by remember { mutableStateOf(false) }

    // Multi-select & bulk update state
    var selectionMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var showBulkUpdateDialog by remember { mutableStateOf(false) }
    var isBulkUpdating by remember { mutableStateOf(false) }
    var bulkUpdateError by remember { mutableStateOf<String?>(null) }

    // Print-outcome confirmation state (WS print_confirm_request + recent archives)
    var restOutcomeConfirms by remember(session) {
        mutableStateOf<List<PendingOutcomeConfirm>>(emptyList())
    }
    var wsOutcomeConfirms by remember(session) {
        mutableStateOf<Map<Int, PendingOutcomeConfirm>>(emptyMap())
    }
    var confirmedArchiveIds by remember(session) { mutableStateOf<Set<Int>>(emptySet()) }
    var busyConfirmArchiveIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var rejectingConfirm by remember { mutableStateOf<PendingOutcomeConfirm?>(null) }
    var isSubmittingReject by remember { mutableStateOf(false) }
    var rejectError by remember { mutableStateOf<String?>(null) }

    var wsRefreshNonce by remember { mutableIntStateOf(0) }

    val printersById = remember(printers) { printers.associateBy { it.id } }
    val selectableIds = remember(activeItems, currentUser, authMode) {
        activeItems
            .filter { item ->
                item.isWaiting && !item.isCrossModel && queueCanModifyOwned(
                    me = currentUser,
                    all = Permissions.QUEUE_UPDATE_ALL,
                    own = Permissions.QUEUE_UPDATE_OWN,
                    createdById = item.createdById,
                    authMode = authMode,
                )
            }
            .map { it.id }
            .toSet()
    }
    LaunchedEffect(selectableIds, selectedTab) {
        if (selectedTab != 0 || selectableIds.isEmpty()) {
            selectionMode = false
            selectedIds = emptySet()
        } else {
            selectedIds = selectedIds.intersect(selectableIds)
        }
    }
    fun canConfirmOutcome(req: PendingOutcomeConfirm): Boolean {
        if (authMode == AuthMode.NONE || currentUser == null || !currentUser.permissionsKnown) {
            return true
        }
        if (currentUser.can(Permissions.ARCHIVES_UPDATE_ALL, authMode)) return true
        if (!currentUser.can(Permissions.ARCHIVES_UPDATE_OWN, authMode)) return false
        return req.createdById == null || req.createdById == currentUser.id
    }
    val pendingOutcomeConfirms = remember(
        restOutcomeConfirms,
        wsOutcomeConfirms,
        confirmedArchiveIds,
        currentUser,
        authMode,
    ) {
        val merged = LinkedHashMap<Int, PendingOutcomeConfirm>()
        for (req in wsOutcomeConfirms.values) {
            if (req.archiveId !in confirmedArchiveIds) merged[req.archiveId] = req
        }
        for (req in restOutcomeConfirms) {
            if (req.archiveId !in confirmedArchiveIds) {
                val existing = merged[req.archiveId]
                merged[req.archiveId] = if (existing == null) {
                    req
                } else {
                    existing.copy(
                        createdById = existing.createdById ?: req.createdById,
                        printerId = existing.printerId ?: req.printerId,
                    )
                }
            }
        }
        merged.values.filter(::canConfirmOutcome)
    }
    val pendingConfirmByArchiveId = remember(pendingOutcomeConfirms) {
        pendingOutcomeConfirms.associateBy { it.archiveId }
    }
    val plateBlockedPrinters = remember(printers, wsStatuses, canClearPlate) {
        if (!canClearPlate) {
            emptyList()
        } else {
            printers.filter { wsStatuses[it.id]?.awaitingPlateClear == true }
        }
    }

    fun showMessage(message: String) {
        scope.launch {
            snackbarHostState.showSnackbar(message)
        }
    }

    suspend fun loadActive(
        isRefresh: Boolean = false,
        silent: Boolean = false,
        suppressError: Boolean = false,
    ) {
        val gen = ++activeLoadGen
        activeLoadsInFlight++
        wsTrailingRefreshPending = false
        when {
            silent -> Unit
            isRefresh -> activeRefreshing = true
            else -> activeLoading = true
        }
        val fallbackPrinters = printers
        var cancelled = false
        try {
            val result = withContext(Dispatchers.IO) {
                coroutineScope {
                    val itemsDeferred = async { session.queue.listActive() }
                    val printersDeferred = async {
                        try {
                            session.printers.list()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.isAuthError || e.isEdgeAccessError) throw e
                            null
                        }
                    }
                    val archivesDeferred = async {
                        try {
                            session.archive.list(limit = 30)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.isUnauthorized || e.isApiKeyOwnerDisabled || e.isEdgeAccessError) throw e
                            if (e.isForbidden) emptyList() else null
                        }
                    }
                    val items = itemsDeferred.await()
                    val fetchedPrinters = printersDeferred.await()
                    val recentArchives = archivesDeferred.await()
                    val lookup = (fetchedPrinters ?: fallbackPrinters).associateBy { it.id }
                    val gates = if (canResume) {
                        session.queue.fetchResumeGates(
                            activeItems = items,
                            fallbackPrinterName = { id -> lookup[id]?.name ?: "Printer #$id" },
                        )
                    } else {
                        QueueResumeGates()
                    }
                    ActiveQueueSnapshot(items, fetchedPrinters, gates, recentArchives)
                }
            }
            if (gen != activeLoadGen) return
            activeItems = result.items
            result.printers?.let { printers = it }
            resumeGates = result.gates
            result.recentArchives?.let { recent ->
                val byId = recent.associateBy { it.id }
                restOutcomeConfirms = recent
                    .filter { it.confirmRequested && it.userVerdict.isNullOrBlank() }
                    .map { archive ->
                        PendingOutcomeConfirm(
                            archiveId = archive.id,
                            printName = archive.displayName,
                            printerId = archive.printerId,
                            createdById = archive.createdById,
                        )
                    }
                val resolvedIds = recent
                    .filter { !it.confirmRequested || !it.userVerdict.isNullOrBlank() }
                    .map { it.id }
                    .toSet()
                if (resolvedIds.isNotEmpty()) {
                    wsOutcomeConfirms = wsOutcomeConfirms - resolvedIds
                }
                // Clear optimistic lock if the server no longer marks the archive confirmed.
                val stillAwaiting = byId.values
                    .filter { it.confirmRequested && it.userVerdict.isNullOrBlank() }
                    .map { it.id }
                    .toSet()
                confirmedArchiveIds = confirmedArchiveIds - (resolvedIds - stillAwaiting)
            }
            activeError = null
            activeLoadedOnce = true
        } catch (e: CancellationException) {
            cancelled = true
            throw e
        } catch (e: Exception) {
            if (gen != activeLoadGen) return
            val message = queueFormatError(e, "Failed to load queue")
            if (activeLoadedOnce) {
                if (!suppressError || activeLoading || activeRefreshing) showMessage(message)
            } else {
                activeError = message
            }
        } finally {
            activeLoadsInFlight = (activeLoadsInFlight - 1).coerceAtLeast(0)
            if (gen == activeLoadGen) {
                activeLoading = false
                activeRefreshing = false
            }
            if (!cancelled && activeLoadsInFlight == 0 && wsTrailingRefreshPending) {
                scope.launch {
                    if (activeLoadsInFlight == 0 && wsTrailingRefreshPending) {
                        loadActive(silent = true, suppressError = true)
                    }
                }
            }
        }
    }

    fun requestWsActiveRefresh() {
        wsTrailingRefreshPending = true
        if (activeLoadsInFlight > 0) return
        scope.launch {
            if (activeLoadsInFlight == 0 && wsTrailingRefreshPending) {
                loadActive(silent = true, suppressError = true)
            }
        }
    }

    suspend fun loadHistory(reset: Boolean, isRefresh: Boolean = false) {
        if (reset) {
            if (isRefresh) historyRefreshing = true else historyLoading = true
        } else {
            if (historyLoadingMore || !historyHasMore) return
            historyLoadingMore = true
        }
        val requestOffset = if (reset) 0 else historyOffset
        try {
            val response = withContext(Dispatchers.IO) {
                session.queue.listHistory(
                    limit = HISTORY_PAGE_SIZE,
                    offset = requestOffset,
                )
            }
            val merged = if (reset) {
                response.items.distinctBy { it.id }
            } else {
                val seen = LinkedHashMap<Int, QueueItem>(historyItems.size + response.items.size)
                for (row in historyItems) seen[row.id] = row
                for (row in response.items) seen[row.id] = row
                seen.values.toList()
            }
            historyItems = merged
            historyTotal = response.total.coerceAtLeast(merged.size)
            historyOffset = requestOffset + response.items.size
            historyHasMore = response.items.isNotEmpty() && historyOffset < historyTotal
            historyError = null
            historyLoadedOnce = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = queueFormatError(e, "Failed to load queue history")
            if (historyLoadedOnce || !reset) {
                showMessage(message)
            } else {
                historyError = message
            }
        } finally {
            historyLoading = false
            historyRefreshing = false
            historyLoadingMore = false
        }
    }

    LaunchedEffect(session) {
        loadActive()
    }

    LaunchedEffect(session, selectedTab) {
        if (selectedTab == 1 && !historyLoadedOnce) {
            loadHistory(reset = true)
        }
    }

    LaunchedEffect(session.ws) {
        session.ws.events.collect { event ->
            when (event) {
                is WsEvent.PlateNotEmpty -> {
                    val refreshed = withContext(Dispatchers.IO) {
                        try {
                            session.printers.getStatusOrNull(event.printerId)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }
                    if (refreshed != null) session.ws.seedStatus(refreshed)
                    wsRefreshNonce++
                }
                is WsEvent.PrintStarted,
                is WsEvent.PrintCompleted,
                -> wsRefreshNonce++
                is WsEvent.PrintConfirmRequest -> {
                    val req = PendingOutcomeConfirm(
                        archiveId = event.archiveId,
                        printName = event.printName ?: "Archive #${event.archiveId}",
                        printerId = event.printerId,
                    )
                    confirmedArchiveIds = confirmedArchiveIds - event.archiveId
                    wsOutcomeConfirms = wsOutcomeConfirms + (event.archiveId to req)
                    wsRefreshNonce++
                }
                is WsEvent.ArchiveUpdated -> {
                    if (event.archiveId in wsOutcomeConfirms ||
                        restOutcomeConfirms.any { it.archiveId == event.archiveId }
                    ) {
                        wsRefreshNonce++
                    }
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(session, wsRefreshNonce) {
        if (wsRefreshNonce > 0) {
            delay(WS_REFRESH_DEBOUNCE_MS)
            requestWsActiveRefresh()
        }
    }

    fun confirmOutcomeGood(req: PendingOutcomeConfirm) {
        if (req.archiveId in busyConfirmArchiveIds) return
        scope.launch {
            busyConfirmArchiveIds = busyConfirmArchiveIds + req.archiveId
            try {
                withContext(Dispatchers.IO) {
                    session.queue.confirmPrintOutcome(
                        archiveId = req.archiveId,
                        verdict = "good",
                        runId = req.runId,
                    )
                }
                confirmedArchiveIds = confirmedArchiveIds + req.archiveId
                wsOutcomeConfirms = wsOutcomeConfirms - req.archiveId
                restOutcomeConfirms = restOutcomeConfirms.filterNot { it.archiveId == req.archiveId }
                showMessage("Confirmed \"${req.printName}\" as succeeded")
                loadActive(silent = true)
                if (historyLoadedOnce) loadHistory(reset = true, isRefresh = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(queueFormatError(e, "Failed to confirm print outcome"))
            } finally {
                busyConfirmArchiveIds = busyConfirmArchiveIds - req.archiveId
            }
        }
    }

    fun runItemAction(itemId: Int, block: suspend () -> Unit) {
        if (itemId in busyItemIds) return
        scope.launch {
            busyItemIds = busyItemIds + itemId
            try {
                block()
            } finally {
                busyItemIds = busyItemIds - itemId
            }
        }
    }

    fun runGateAction(key: String, block: suspend () -> Unit) {
        if (key in busyGateKeys) return
        scope.launch {
            busyGateKeys = busyGateKeys + key
            try {
                block()
            } finally {
                busyGateKeys = busyGateKeys - key
            }
        }
    }

    fun moveWaitingItem(item: QueueItem, delta: Int) {
        if (isReordering) return
        val printing = activeItems.filter { it.statusKind == QueueItemStatusKind.PRINTING }
        val waiting = activeItems.filter { it.statusKind != QueueItemStatusKind.PRINTING }
        val fromIndex = waiting.indexOfFirst { it.id == item.id }
        val toIndex = fromIndex + delta
        if (fromIndex < 0 || toIndex !in waiting.indices) return
        val previous = activeItems
        val reorderedWaiting = waiting.toMutableList()
        val moved = reorderedWaiting.removeAt(fromIndex)
        reorderedWaiting.add(toIndex, moved)
        activeItems = printing + reorderedWaiting.mapIndexed { idx, row -> row.copy(position = idx + 1) }
        scope.launch {
            isReordering = true
            try {
                withContext(Dispatchers.IO) {
                    session.queue.reorder(reorderedWaiting.map { it.id })
                }
                loadActive(silent = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                activeItems = previous
                showMessage(queueFormatError(e, "Failed to reorder queue"))
            } finally {
                isReordering = false
            }
        }
    }

    fun startJob(item: QueueItem, printerIdOverride: Int? = null) {
        if (printerIdOverride == null && item.printerId == null && !item.isCrossModel) {
            if (printers.isEmpty()) {
                showMessage("No printers available to assign this job")
            } else {
                startPickerItem = item
            }
            return
        }
        runItemAction(item.id) {
            try {
                withContext(Dispatchers.IO) {
                    if (printerIdOverride != null && !item.isCrossModel) {
                        session.queue.startOnPrinter(item, printerIdOverride)
                    } else {
                        session.queue.startItem(item.id)
                    }
                }
                showMessage("Started ${item.displayName}")
                loadActive(silent = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isRouteAbsent) {
                    showMessage("Starting queued jobs is not supported by this server")
                } else {
                    showMessage(queueFormatError(e, "Failed to start job"))
                }
            } catch (e: Exception) {
                showMessage(queueFormatError(e, "Failed to start job"))
            }
        }
    }

    fun startJobNow(item: QueueItem) {
        runItemAction(item.id) {
            try {
                val accepted = withContext(Dispatchers.IO) {
                    session.queue.startNow(item.id)
                }
                if (!accepted) {
                    startNowSupported = false
                    showMessage("Start now is not supported by this server")
                } else {
                    showMessage("Starting ${item.displayName} now")
                    loadActive(silent = true)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isRouteAbsent) {
                    startNowSupported = false
                    showMessage("Start now is not supported by this server")
                } else {
                    showMessage(queueFormatError(e, "Failed to start job now"))
                }
            } catch (e: Exception) {
                showMessage(queueFormatError(e, "Failed to start job now"))
            }
        }
    }

    fun duplicateJob(item: QueueItem) {
        runItemAction(item.id) {
            try {
                val result = withContext(Dispatchers.IO) {
                    session.queue.duplicateItems(listOf(item.id))
                }
                when {
                    result == null -> {
                        duplicateSupported = false
                        showMessage("Duplicate is not supported by this server")
                    }
                    result.createdIds.isNotEmpty() -> {
                        showMessage("Duplicated ${item.displayName}")
                        loadActive(silent = true)
                    }
                    else -> showMessage("Could not duplicate ${item.displayName}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isRouteAbsent) {
                    duplicateSupported = false
                    showMessage("Duplicate is not supported by this server")
                } else {
                    showMessage(queueFormatError(e, "Failed to duplicate job"))
                }
            } catch (e: Exception) {
                showMessage(queueFormatError(e, "Failed to duplicate job"))
            }
        }
    }

    fun executeConfirm(confirm: PendingQueueConfirm) {
        pendingConfirm = null
        when (confirm) {
            is PendingQueueConfirm.Cancel -> runItemAction(confirm.item.id) {
                try {
                    withContext(Dispatchers.IO) { session.queue.cancelItem(confirm.item.id) }
                    showMessage("Cancelled ${confirm.item.displayName}")
                    loadActive(silent = true)
                    if (historyLoadedOnce) loadHistory(reset = true, isRefresh = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    showMessage(queueFormatError(e, "Failed to cancel job"))
                }
            }
            is PendingQueueConfirm.Stop -> runItemAction(confirm.item.id) {
                try {
                    withContext(Dispatchers.IO) { session.queue.stopItem(confirm.item.id) }
                    val verb = if (confirm.abandoned) "Marked stopped" else "Stopped"
                    showMessage("$verb: ${confirm.item.displayName}")
                    loadActive(silent = true)
                    if (historyLoadedOnce) loadHistory(reset = true, isRefresh = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    showMessage(queueFormatError(e, "Failed to stop print"))
                }
            }
            is PendingQueueConfirm.DeleteActive -> runItemAction(confirm.item.id) {
                try {
                    val deleted = withContext(Dispatchers.IO) { session.queue.deleteItem(confirm.item.id) }
                    showMessage(
                        if (deleted) {
                            "Deleted ${confirm.item.displayName}"
                        } else {
                            "Kept as cancelled: ${confirm.item.displayName}"
                        },
                    )
                    loadActive(silent = true)
                    if (historyLoadedOnce) loadHistory(reset = true, isRefresh = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    showMessage(queueFormatError(e, "Failed to delete job"))
                }
            }
            is PendingQueueConfirm.DeleteHistory -> runItemAction(confirm.item.id) {
                try {
                    val deleted = withContext(Dispatchers.IO) {
                        session.queue.deleteHistoryItem(confirm.item.id)
                    }
                    if (deleted) {
                        historyItems = historyItems.filterNot { it.id == confirm.item.id }
                        historyTotal = (historyTotal - 1).coerceAtLeast(historyItems.size)
                        historyOffset = (historyOffset - 1).coerceAtLeast(0)
                        showMessage("Deleted history entry")
                    } else {
                        showMessage("Entry was kept as cancelled")
                        loadHistory(reset = true, isRefresh = true)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    showMessage(queueFormatError(e, "Failed to delete history entry"))
                }
            }
            PendingQueueConfirm.ClearHistory -> {
                if (isClearingHistory) return
                scope.launch {
                    isClearingHistory = true
                    try {
                        val res = withContext(Dispatchers.IO) { session.queue.clearHistory() }
                        val msg = if (res.kept > 0) {
                            "Cleared ${res.cleared} entries (${res.kept} kept)"
                        } else {
                            "Cleared ${res.cleared} entries"
                        }
                        showMessage(msg)
                        loadHistory(reset = true, isRefresh = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showMessage(queueFormatError(e, "Failed to clear history"))
                    } finally {
                        isClearingHistory = false
                    }
                }
            }
        }
    }

    Scaffold(
        modifier = modifier,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            if (selectedTab == 0 && selectionMode) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                selectionMode = false
                                selectedIds = emptySet()
                            },
                            enabled = !isBulkUpdating,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Exit selection",
                            )
                        }
                    },
                    title = { Text(text = "${selectedIds.size} selected") },
                    actions = {
                        val allSelected = selectableIds.isNotEmpty() && selectedIds.size == selectableIds.size
                        IconButton(
                            onClick = {
                                selectedIds = if (allSelected) emptySet() else selectableIds
                            },
                            enabled = selectableIds.isNotEmpty() && !isBulkUpdating,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Checklist,
                                contentDescription = if (allSelected) "Deselect all" else "Select all",
                            )
                        }
                        TextButton(
                            onClick = {
                                bulkUpdateError = null
                                showBulkUpdateDialog = true
                            },
                            enabled = selectedIds.isNotEmpty() && !isBulkUpdating,
                        ) {
                            Text(text = "Update")
                        }
                    },
                )
            } else {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onOpenDrawer) {
                            Icon(
                                imageVector = Icons.Rounded.Menu,
                                contentDescription = "Open menu",
                            )
                        }
                    },
                    title = { Text(text = "Queue") },
                    actions = {
                        if (selectedTab == 1 && historyItems.isNotEmpty() && canClearHistory) {
                            IconButton(
                                onClick = { pendingConfirm = PendingQueueConfirm.ClearHistory },
                                enabled = !isClearingHistory,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteSweep,
                                    contentDescription = "Clear history",
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    if (selectedTab == 0) {
                                        loadActive(isRefresh = true)
                                    } else {
                                        loadHistory(reset = true, isRefresh = true)
                                    }
                                }
                            },
                            enabled = if (selectedTab == 0) !activeLoading && !activeRefreshing else !historyLoading && !historyRefreshing,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh",
                            )
                        }
                        if (selectedTab == 0 && (canCreate || selectableIds.isNotEmpty())) {
                            Box {
                                IconButton(onClick = { overflowExpanded = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "More actions",
                                    )
                                }
                                DropdownMenu(
                                    expanded = overflowExpanded,
                                    onDismissRequest = { overflowExpanded = false },
                                ) {
                                    if (selectableIds.isNotEmpty()) {
                                        DropdownMenuItem(
                                            text = { Text(text = "Select items") },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Checklist,
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                overflowExpanded = false
                                                selectedIds = emptySet()
                                                selectionMode = true
                                            },
                                        )
                                    }
                                    if (canCreate) {
                                        DropdownMenuItem(
                                            text = { Text(text = "Add to queue") },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Add,
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                overflowExpanded = false
                                                showEnqueueDialog = true
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(text = "Cross-model job") },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.Layers,
                                                    contentDescription = null,
                                                )
                                            },
                                            onClick = {
                                                overflowExpanded = false
                                                showCrossModelDialog = true
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    },
                )
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                val activeLabel = if (activeItems.isNotEmpty()) "Active (${activeItems.size})" else "Active"
                val historyLabel = if (historyLoadedOnce && historyTotal > 0) "History ($historyTotal)" else "History"
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(text = activeLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(text = historyLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }

            if (selectedTab == 0) {
                ActiveQueueTab(
                    session = session,
                    currentUser = currentUser,
                    authMode = authMode,
                    items = activeItems,
                    printersById = printersById,
                    wsStatuses = wsStatuses,
                    resumeGates = resumeGates,
                    plateBlockedPrinters = plateBlockedPrinters,
                    outcomeConfirms = pendingOutcomeConfirms,
                    pendingConfirmByArchiveId = pendingConfirmByArchiveId,
                    confirmedArchiveIds = confirmedArchiveIds,
                    busyConfirmArchiveIds = busyConfirmArchiveIds,
                    selectionMode = selectionMode,
                    selectedIds = selectedIds,
                    selectableIds = selectableIds,
                    isLoading = activeLoading && !activeLoadedOnce,
                    isRefreshing = activeRefreshing,
                    errorMessage = activeError,
                    busyItemIds = busyItemIds,
                    busyGateKeys = busyGateKeys,
                    isReordering = isReordering,
                    duplicateSupported = duplicateSupported && canCreate,
                    startNowSupported = startNowSupported,
                    is24Hour = is24Hour,
                    onRefresh = { scope.launch { loadActive(isRefresh = true) } },
                    onRetry = { scope.launch { loadActive() } },
                    onResumePrinterGate = { gate ->
                        runGateAction("printer:${gate.printerId}") {
                            try {
                                val res = withContext(Dispatchers.IO) {
                                    session.queue.resumePrinterGate(gate.printerId)
                                }
                                showMessage("Resumed ${gate.name} (${res.restored} restored)")
                                loadActive(silent = true)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                showMessage(queueFormatError(e, "Failed to resume ${gate.name}"))
                            }
                        }
                    },
                    onResumeModelGate = { gate ->
                        runGateAction("model:${gate.model}") {
                            try {
                                withContext(Dispatchers.IO) {
                                    session.queue.resumeModelGate(gate.model)
                                }
                                showMessage("Resumed ${gate.model} queue")
                                loadActive(silent = true)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                showMessage(queueFormatError(e, "Failed to resume ${gate.model}"))
                            }
                        }
                    },
                    onClearPlateGate = { printer ->
                        runGateAction("plate:${printer.id}") {
                            try {
                                val cleared = withContext(Dispatchers.IO) {
                                    session.queue.clearPlate(printer.id)
                                }
                                if (cleared) {
                                    session.ws.clearPlateGate(printer.id)
                                    showMessage("Plate cleared on ${printer.name}")
                                    loadActive(silent = true)
                                } else {
                                    showMessage("Plate clear is not supported by this server")
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                showMessage(queueFormatError(e, "Failed to clear plate gate"))
                            }
                        }
                    },
                    onMoveUp = { moveWaitingItem(it, -1) },
                    onMoveDown = { moveWaitingItem(it, 1) },
                    onStart = { startJob(it) },
                    onStartNow = { startJobNow(it) },
                    onOpenMapping = onOpenMapping,
                    onOpenPrinter = onOpenPrinter,
                    onEdit = { editingItem = it },
                    onDuplicate = { duplicateJob(it) },
                    onRequestCancel = { pendingConfirm = PendingQueueConfirm.Cancel(it) },
                    onRequestStop = { item, abandoned ->
                        pendingConfirm = PendingQueueConfirm.Stop(item, abandoned)
                    },
                    onRequestDelete = { pendingConfirm = PendingQueueConfirm.DeleteActive(it) },
                    onToggleSelect = { id ->
                        if (id in selectableIds) {
                            selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
                        }
                    },
                    canConfirmOutcome = ::canConfirmOutcome,
                    onConfirmGood = ::confirmOutcomeGood,
                    onRequestReject = { req ->
                        rejectError = null
                        rejectingConfirm = req
                    },
                )
            } else {
                QueueHistoryTab(
                    session = session,
                    currentUser = currentUser,
                    authMode = authMode,
                    items = historyItems,
                    printersById = printersById,
                    pendingConfirmByArchiveId = pendingConfirmByArchiveId,
                    confirmedArchiveIds = confirmedArchiveIds,
                    busyConfirmArchiveIds = busyConfirmArchiveIds,
                    isLoading = historyLoading && !historyLoadedOnce,
                    isRefreshing = historyRefreshing,
                    isLoadingMore = historyLoadingMore,
                    hasMore = historyHasMore,
                    errorMessage = historyError,
                    busyItemIds = busyItemIds,
                    canClearHistory = canClearHistory,
                    isClearingHistory = isClearingHistory,
                    is24Hour = is24Hour,
                    onRefresh = { scope.launch { loadHistory(reset = true, isRefresh = true) } },
                    onRetry = { scope.launch { loadHistory(reset = true) } },
                    onLoadMore = { scope.launch { loadHistory(reset = false) } },
                    onRequestDelete = { pendingConfirm = PendingQueueConfirm.DeleteHistory(it) },
                    onRequestClearHistory = { pendingConfirm = PendingQueueConfirm.ClearHistory },
                    canConfirmOutcome = ::canConfirmOutcome,
                    onConfirmGood = ::confirmOutcomeGood,
                    onRequestReject = { req ->
                        rejectError = null
                        rejectingConfirm = req
                    },
                )
            }
        }
    }

    val currentConfirm = pendingConfirm
    if (currentConfirm != null) {
        when (currentConfirm) {
            is PendingQueueConfirm.Cancel -> ConfirmDialog(
                title = "Cancel queued job?",
                body = "Cancel \"${currentConfirm.item.displayName}\"?",
                confirmLabel = "Cancel job",
                destructive = true,
                onConfirm = { executeConfirm(currentConfirm) },
                onDismiss = { pendingConfirm = null },
            )
            is PendingQueueConfirm.Stop -> ConfirmDialog(
                title = if (currentConfirm.abandoned) "Mark print stopped?" else "Stop active print?",
                body = if (currentConfirm.abandoned) {
                    "The printer does not report an active job. Mark \"${currentConfirm.item.displayName}\" as cancelled?"
                } else {
                    "Stop \"${currentConfirm.item.displayName}\" now? The current print will be aborted."
                },
                confirmLabel = if (currentConfirm.abandoned) "Mark stopped" else "Stop print",
                destructive = true,
                onConfirm = { executeConfirm(currentConfirm) },
                onDismiss = { pendingConfirm = null },
            )
            is PendingQueueConfirm.DeleteActive -> ConfirmDialog(
                title = "Delete queue item?",
                body = "Remove \"${currentConfirm.item.displayName}\" from the queue?",
                confirmLabel = "Delete",
                destructive = true,
                onConfirm = { executeConfirm(currentConfirm) },
                onDismiss = { pendingConfirm = null },
            )
            is PendingQueueConfirm.DeleteHistory -> ConfirmDialog(
                title = "Delete history entry?",
                body = "Remove \"${currentConfirm.item.displayName}\" from queue history?",
                confirmLabel = "Delete",
                destructive = true,
                onConfirm = { executeConfirm(currentConfirm) },
                onDismiss = { pendingConfirm = null },
            )
            PendingQueueConfirm.ClearHistory -> ConfirmDialog(
                title = "Clear queue history?",
                body = "Remove all completed, failed, skipped, and cancelled entries from queue history?",
                confirmLabel = "Clear",
                destructive = true,
                onConfirm = { executeConfirm(currentConfirm) },
                onDismiss = { pendingConfirm = null },
            )
        }
    }

    val itemToEdit = editingItem
    if (itemToEdit != null) {
        EditQueueItemDialog(
            item = itemToEdit,
            printers = printers,
            onDismiss = { editingItem = null },
            onSave = { request ->
                editingItem = null
                if (request.toJson().length() == 0) return@EditQueueItemDialog
                runItemAction(itemToEdit.id) {
                    try {
                        withContext(Dispatchers.IO) {
                            session.queue.updateItem(itemToEdit.id, request)
                        }
                        showMessage("Updated ${itemToEdit.displayName}")
                        loadActive(silent = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showMessage(queueFormatError(e, "Failed to update job"))
                    }
                }
            },
        )
    }

    val itemToStart = startPickerItem
    if (itemToStart != null) {
        StartPrinterPickerDialog(
            item = itemToStart,
            printers = printers,
            onDismiss = { startPickerItem = null },
            onSelectPrinter = { printerId ->
                startPickerItem = null
                startJob(itemToStart, printerIdOverride = printerId)
            },
        )
    }

    val pendingReject = rejectingConfirm
    if (pendingReject != null) {
        RejectOutcomeDialog(
            printName = pendingReject.printName,
            isSubmitting = isSubmittingReject,
            errorMessage = rejectError,
            onDismiss = { if (!isSubmittingReject) rejectingConfirm = null },
            onConfirm = { failureReason ->
                scope.launch {
                    isSubmittingReject = true
                    rejectError = null
                    busyConfirmArchiveIds = busyConfirmArchiveIds + pendingReject.archiveId
                    try {
                        withContext(Dispatchers.IO) {
                            session.queue.confirmPrintOutcome(
                                archiveId = pendingReject.archiveId,
                                verdict = "reject",
                                failureReason = failureReason,
                                runId = pendingReject.runId,
                            )
                        }
                        confirmedArchiveIds = confirmedArchiveIds + pendingReject.archiveId
                        wsOutcomeConfirms = wsOutcomeConfirms - pendingReject.archiveId
                        restOutcomeConfirms = restOutcomeConfirms.filterNot {
                            it.archiveId == pendingReject.archiveId
                        }
                        rejectingConfirm = null
                        showMessage("Marked \"${pendingReject.printName}\" as failed")
                        loadActive(silent = true)
                        if (historyLoadedOnce) loadHistory(reset = true, isRefresh = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        rejectError = queueFormatError(e, "Failed to save outcome")
                    } finally {
                        isSubmittingReject = false
                        busyConfirmArchiveIds = busyConfirmArchiveIds - pendingReject.archiveId
                    }
                }
            },
        )
    }

    if (showBulkUpdateDialog) {
        val targetIds = selectedIds.toList()
        BulkUpdateQueueDialog(
            selectedCount = targetIds.size,
            printers = printers,
            isSubmitting = isBulkUpdating,
            errorMessage = bulkUpdateError,
            onDismiss = { if (!isBulkUpdating) showBulkUpdateDialog = false },
            onConfirm = { changes ->
                scope.launch {
                    isBulkUpdating = true
                    bulkUpdateError = null
                    try {
                        val res = withContext(Dispatchers.IO) {
                            session.queue.bulkUpdate(targetIds, changes)
                        }
                        showBulkUpdateDialog = false
                        selectionMode = false
                        selectedIds = emptySet()
                        val word = if (res.updatedCount == 1) "item" else "items"
                        val msg = if (res.skippedCount > 0) {
                            "Updated ${res.updatedCount} $word (${res.skippedCount} skipped)"
                        } else {
                            "Updated ${res.updatedCount} $word"
                        }
                        showMessage(msg)
                        loadActive(silent = true)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        bulkUpdateError = queueFormatError(e, "Failed to update selected items")
                    } finally {
                        isBulkUpdating = false
                    }
                }
            },
        )
    }

    if (showCrossModelDialog) {
        CrossModelEnqueueDialog(
            session = session,
            onDismiss = { showCrossModelDialog = false },
            onEnqueued = {
                showCrossModelDialog = false
                showMessage("Added cross-model job to queue")
                scope.launch { loadActive(silent = true) }
            },
        )
    }

    if (showEnqueueDialog) {
        EnqueueItemDialog(
            session = session,
            printers = printers,
            onDismiss = { showEnqueueDialog = false },
            onEnqueued = {
                showEnqueueDialog = false
                showMessage("Added item to queue")
                scope.launch { loadActive(silent = true) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActiveQueueTab(
    session: Session,
    currentUser: CurrentUser?,
    authMode: AuthMode,
    items: List<QueueItem>,
    printersById: Map<Int, Printer>,
    wsStatuses: Map<Int, PrinterStatus>,
    resumeGates: QueueResumeGates,
    plateBlockedPrinters: List<Printer>,
    outcomeConfirms: List<PendingOutcomeConfirm>,
    pendingConfirmByArchiveId: Map<Int, PendingOutcomeConfirm>,
    confirmedArchiveIds: Set<Int>,
    busyConfirmArchiveIds: Set<Int>,
    selectionMode: Boolean,
    selectedIds: Set<Int>,
    selectableIds: Set<Int>,
    isLoading: Boolean,
    isRefreshing: Boolean,
    errorMessage: String?,
    busyItemIds: Set<Int>,
    busyGateKeys: Set<String>,
    isReordering: Boolean,
    duplicateSupported: Boolean,
    startNowSupported: Boolean,
    is24Hour: Boolean,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onResumePrinterGate: (GateBlockedPrinter) -> Unit,
    onResumeModelGate: (GateBlockedModel) -> Unit,
    onClearPlateGate: (Printer) -> Unit,
    onMoveUp: (QueueItem) -> Unit,
    onMoveDown: (QueueItem) -> Unit,
    onStart: (QueueItem) -> Unit,
    onStartNow: (QueueItem) -> Unit,
    onOpenMapping: (Int) -> Unit,
    onOpenPrinter: (Int) -> Unit,
    onEdit: (QueueItem) -> Unit,
    onDuplicate: (QueueItem) -> Unit,
    onRequestCancel: (QueueItem) -> Unit,
    onRequestStop: (QueueItem, Boolean) -> Unit,
    onRequestDelete: (QueueItem) -> Unit,
    onToggleSelect: (Int) -> Unit,
    canConfirmOutcome: (PendingOutcomeConfirm) -> Boolean,
    onConfirmGood: (PendingOutcomeConfirm) -> Unit,
    onRequestReject: (PendingOutcomeConfirm) -> Unit,
) {
    when {
        isLoading -> LoadingState(message = "Loading queue…")
        errorMessage != null && items.isEmpty() -> ErrorState(message = errorMessage, onRetry = onRetry)
        else -> {
            val waitingIndexById = remember(items) {
                items.filter { it.statusKind != QueueItemStatusKind.PRINTING }
                    .mapIndexed { idx, row -> row.id to idx }
                    .toMap()
            }
            val waitingCount = waitingIndexById.size
            val hasBanners = !resumeGates.isEmpty ||
                plateBlockedPrinters.isNotEmpty() ||
                outcomeConfirms.isNotEmpty()

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                if (items.isEmpty() && !hasBanners) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                    ) {
                        item(key = "empty-active") {
                            EmptyState(
                                icon = Icons.Rounded.Inbox,
                                title = "Queue is empty",
                                subtitle = "Add prints from Library or reprint from Archive.",
                                modifier = Modifier.fillParentMaxSize(),
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(
                            items = outcomeConfirms,
                            key = { "outcome-confirm-${it.archiveId}" },
                        ) { req ->
                            val printerLabel = req.printerId?.let {
                                printersById[it]?.name ?: "Printer #$it"
                            }
                            OutcomeConfirmBanner(
                                request = req,
                                printerName = printerLabel,
                                busy = req.archiveId in busyConfirmArchiveIds,
                                onConfirmGood = { onConfirmGood(req) },
                                onRequestReject = { onRequestReject(req) },
                            )
                        }
                        items(
                            items = resumeGates.printers,
                            key = { "printer-gate-${it.printerId}" },
                        ) { gate ->
                            val skippedWord = if (gate.skipped == 1) "job" else "jobs"
                            GateResumeBanner(
                                message = "${gate.name} paused after failure · ${gate.skipped} skipped $skippedWord",
                                busy = "printer:${gate.printerId}" in busyGateKeys,
                                onResume = { onResumePrinterGate(gate) },
                            )
                        }
                        items(
                            items = resumeGates.models,
                            key = { "model-gate-${it.model}" },
                        ) { gate ->
                            val waitingWord = if (gate.waiting == 1) "job" else "jobs"
                            GateResumeBanner(
                                message = "${gate.model} paused after failure · ${gate.waiting} waiting $waitingWord",
                                busy = "model:${gate.model}" in busyGateKeys,
                                onResume = { onResumeModelGate(gate) },
                            )
                        }
                        items(
                            items = plateBlockedPrinters,
                            key = { "plate-gate-${it.id}" },
                        ) { printer ->
                            GateResumeBanner(
                                message = "${printer.name} waiting for plate clear",
                                busy = "plate:${printer.id}" in busyGateKeys,
                                onResume = { onClearPlateGate(printer) },
                            )
                        }
                        items(
                            items = items,
                            key = { "active-${it.id}" },
                        ) { item ->
                            val waitingIndex = waitingIndexById[item.id]
                            val canUpdate = queueCanModifyOwned(
                                me = currentUser,
                                all = Permissions.QUEUE_UPDATE_ALL,
                                own = Permissions.QUEUE_UPDATE_OWN,
                                createdById = item.createdById,
                                authMode = authMode,
                            )
                            val canDelete = queueCanModifyOwned(
                                me = currentUser,
                                all = Permissions.QUEUE_DELETE_ALL,
                                own = Permissions.QUEUE_DELETE_OWN,
                                createdById = item.createdById,
                                authMode = authMode,
                            )
                            val canStart = queueCanStart(
                                me = currentUser,
                                item = item,
                                authMode = authMode,
                            )
                            val itemConfirm = resolveItemOutcomeConfirm(
                                item = item,
                                pendingByArchiveId = pendingConfirmByArchiveId,
                                confirmedArchiveIds = confirmedArchiveIds,
                            )?.takeIf(canConfirmOutcome)
                            ActiveQueueCard(
                                session = session,
                                item = item,
                                printerName = item.printerId?.let { printersById[it]?.name ?: item.printerName ?: "Printer #$it" },
                                printerBusy = item.printerId?.let { wsStatuses[it]?.isJobActive == true } ?: false,
                                waitingIndex = waitingIndex,
                                waitingCount = waitingCount,
                                isBusy = item.id in busyItemIds,
                                isReordering = isReordering,
                                canUpdate = canUpdate,
                                canDelete = canDelete,
                                canStart = canStart,
                                showDuplicate = duplicateSupported,
                                showStartNow = startNowSupported,
                                is24Hour = is24Hour,
                                onMoveUp = { onMoveUp(item) },
                                onMoveDown = { onMoveDown(item) },
                                onStart = { onStart(item) },
                                onStartNow = { onStartNow(item) },
                                onOpenMapping = { onOpenMapping(item.id) },
                                onOpenPrinter = { item.printerId?.let(onOpenPrinter) },
                                onEdit = { onEdit(item) },
                                onDuplicate = { onDuplicate(item) },
                                onRequestCancel = { onRequestCancel(item) },
                                onRequestStop = { abandoned -> onRequestStop(item, abandoned) },
                                onRequestDelete = { onRequestDelete(item) },
                                selectionMode = selectionMode,
                                selected = item.id in selectedIds,
                                selectable = item.id in selectableIds,
                                onToggleSelect = { onToggleSelect(item.id) },
                                awaitingOutcomeConfirm = itemConfirm != null,
                                isConfirmBusy = itemConfirm != null && itemConfirm.archiveId in busyConfirmArchiveIds,
                                onConfirmGood = { itemConfirm?.let(onConfirmGood) },
                                onConfirmFailed = { itemConfirm?.let(onRequestReject) },
                            )
                        }
                        if (items.isEmpty()) {
                            item(key = "no-active-with-banners") {
                                EmptyState(
                                    icon = Icons.Rounded.Inbox,
                                    title = "No active jobs",
                                    subtitle = "Resume a paused queue above to restore skipped items.",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 32.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GateResumeBanner(
    message: String,
    busy: Boolean,
    onResume: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = QUEUE_COLOR_WARNING.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, QUEUE_COLOR_WARNING.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = QUEUE_COLOR_WARNING,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = onResume,
                enabled = !busy,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            ) {
                if (busy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(text = "Resume")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActiveQueueCard(
    session: Session?,
    item: QueueItem,
    printerName: String?,
    printerBusy: Boolean,
    waitingIndex: Int?,
    waitingCount: Int,
    isBusy: Boolean,
    isReordering: Boolean,
    canUpdate: Boolean,
    canDelete: Boolean,
    canStart: Boolean,
    showDuplicate: Boolean,
    showStartNow: Boolean,
    is24Hour: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onStart: () -> Unit,
    onStartNow: () -> Unit,
    onOpenMapping: () -> Unit,
    onOpenPrinter: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onRequestCancel: () -> Unit,
    onRequestStop: (Boolean) -> Unit,
    onRequestDelete: () -> Unit,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    selectable: Boolean = false,
    onToggleSelect: () -> Unit = {},
    awaitingOutcomeConfirm: Boolean = false,
    isConfirmBusy: Boolean = false,
    onConfirmGood: () -> Unit = {},
    onConfirmFailed: () -> Unit = {},
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isPreview = LocalInspectionMode.current
    val thumbUrl = remember(session, isPreview, item.archiveId, item.archiveDeleted, item.archiveThumbnail, item.libraryFileId, item.libraryFileThumbnail) {
        when {
            session != null -> queueThumbnailUrl(session, item)
            isPreview -> item.libraryFileThumbnail?.takeIf { it.isNotBlank() }
            else -> null
        }
    }
    val swatches = remember(item.filamentColor) { parseSwatchList(item.filamentColor) }
    val timeLabel = remember(item.scheduledTime, item.createdAt, is24Hour) {
        val scheduled = queueFormatTimestamp(item.scheduledTime, is24Hour)
        if (scheduled != null) {
            "Scheduled $scheduled"
        } else {
            queueFormatTimestamp(item.createdAt, is24Hour)
        }
    }
    val removal = remember(item.statusKind, printerBusy) {
        queueRemovalFor(item.statusKind, printerBusy)
    }
    val colorScheme = MaterialTheme.colorScheme

    OutlinedCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (selectionMode && selectable) {
                    Modifier.clickable(onClick = onToggleSelect)
                } else {
                    Modifier
                },
            ),
        shape = RoundedCornerShape(14.dp),
        border = if (selectionMode && selected) {
            BorderStroke(1.5.dp, colorScheme.primary)
        } else {
            CardDefaults.outlinedCardBorder()
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                if (selectionMode) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = { onToggleSelect() },
                        enabled = selectable,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
                QueueThumbnail(
                    session = session,
                    url = thumbUrl,
                    contentDescription = item.displayName,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = item.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        StatusChip(
                            label = queueStatusLabel(item.statusKind),
                            color = queueStatusColor(item.statusKind, colorScheme),
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (printerName != null && item.printerId != null) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onOpenPrinter),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Print,
                                        contentDescription = null,
                                        tint = colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = printerName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colorScheme.onSecondaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        } else {
                            val targetText = when {
                                !item.targetModel.isNullOrBlank() -> "Any ${item.targetModel}"
                                item.isCrossModel -> "Cross-model (${item.variants.size.coerceAtLeast(2)})"
                                else -> "Unassigned"
                            }
                            SmallMetaPill(text = targetText)
                        }

                        if (item.plateId != null && item.plateId > 1) {
                            SmallMetaPill(text = "Plate ${item.plateId}")
                        }
                        if (item.manualStart) {
                            SmallMetaPill(text = "Manual")
                        }
                        if (item.requirePreviousSuccess) {
                            SmallMetaPill(text = "Gated")
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (swatches.isNotEmpty()) {
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                swatches.forEach { hex ->
                                    FilamentSwatch(hex = hex, size = 14.dp)
                                }
                            }
                        }
                        val meta = buildList {
                            item.filamentType?.takeIf { it.isNotBlank() }?.let(::add)
                            item.filamentUsedGrams?.let { add(queueFormatGrams(it)) }
                            item.printTimeSeconds?.takeIf { it > 0 }?.let {
                                add(DateTimeUtils.formatDurationSeconds(it.toLong()))
                            }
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
                    }

                    if (timeLabel != null) {
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            val note = item.errorMessage ?: item.waitingReason
            if (!note.isNullOrBlank()) {
                val isError = !item.errorMessage.isNullOrBlank()
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isError) colorScheme.error else colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!selectionMode && awaitingOutcomeConfirm) {
                OutcomeConfirmButtons(
                    busy = isConfirmBusy,
                    onConfirmGood = onConfirmGood,
                    onRequestReject = onConfirmFailed,
                )
            }

            if (!selectionMode) {
            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (waitingIndex != null) {
                    Text(
                        text = "#${waitingIndex + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 4.dp),
                    )
                    IconButton(
                        onClick = onMoveUp,
                        enabled = waitingIndex > 0 && !isReordering && !isBusy && canUpdate,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = "Move up",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = onMoveDown,
                        enabled = waitingIndex < waitingCount - 1 && !isReordering && !isBusy && canUpdate,
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Move down",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    if (item.isWaiting && item.hasSource && !item.isCrossModel && canUpdate) {
                        TextButton(
                            onClick = onOpenMapping,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Palette,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Filaments")
                        }
                    }
                    if (item.isWaiting && canStart) {
                        FilledTonalButton(
                            onClick = onStart,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(text = "Start")
                        }
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MoreVert,
                                contentDescription = "More actions",
                            )
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            if ((item.isWaiting || item.statusKind == QueueItemStatusKind.PRINTING) && showStartNow && canStart) {
                                DropdownMenuItem(
                                    text = { Text("Start now") },
                                    leadingIcon = { Icon(Icons.Rounded.FastForward, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onStartNow()
                                    },
                                )
                            }
                            if (item.isWaiting && item.hasSource) {
                                DropdownMenuItem(
                                    text = { Text("Filament mapping") },
                                    leadingIcon = { Icon(Icons.Rounded.Palette, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onOpenMapping()
                                    },
                                )
                            }
                            if (item.isWaiting && !item.isCrossModel && canUpdate) {
                                DropdownMenuItem(
                                    text = { Text("Assign / edit") },
                                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onEdit()
                                    },
                                )
                            }
                            if (item.printerId != null) {
                                DropdownMenuItem(
                                    text = { Text("Open printer") },
                                    leadingIcon = { Icon(Icons.Rounded.Print, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onOpenPrinter()
                                    },
                                )
                            }
                            if (showDuplicate) {
                                DropdownMenuItem(
                                    text = { Text("Duplicate") },
                                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onDuplicate()
                                    },
                                )
                            }
                            when (removal) {
                                QueueRemoval.CANCEL -> {
                                    if (canUpdate || canDelete) {
                                        DropdownMenuItem(
                                            text = { Text("Cancel job") },
                                            leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                onRequestCancel()
                                            },
                                        )
                                    }
                                    if (canDelete) {
                                        DropdownMenuItem(
                                            text = { Text("Delete", color = colorScheme.error) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.Delete,
                                                    contentDescription = null,
                                                    tint = colorScheme.error,
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                onRequestDelete()
                                            },
                                        )
                                    }
                                }
                                QueueRemoval.STOP_PRINT -> {
                                    if (canUpdate || canDelete) {
                                        DropdownMenuItem(
                                            text = { Text("Stop print", color = colorScheme.error) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.Stop,
                                                    contentDescription = null,
                                                    tint = colorScheme.error,
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                onRequestStop(false)
                                            },
                                        )
                                    }
                                }
                                QueueRemoval.STOP_ABANDONED -> {
                                    if (canUpdate || canDelete) {
                                        DropdownMenuItem(
                                            text = { Text("Mark stopped", color = colorScheme.error) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.Stop,
                                                    contentDescription = null,
                                                    tint = colorScheme.error,
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                onRequestStop(true)
                                            },
                                        )
                                    }
                                }
                                QueueRemoval.DELETE -> {
                                    if (canDelete) {
                                        DropdownMenuItem(
                                            text = { Text("Delete", color = colorScheme.error) },
                                            leadingIcon = {
                                                Icon(
                                                    Icons.Rounded.Delete,
                                                    contentDescription = null,
                                                    tint = colorScheme.error,
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                onRequestDelete()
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueHistoryTab(
    session: Session,
    currentUser: CurrentUser?,
    authMode: AuthMode,
    items: List<QueueItem>,
    printersById: Map<Int, Printer>,
    pendingConfirmByArchiveId: Map<Int, PendingOutcomeConfirm>,
    confirmedArchiveIds: Set<Int>,
    busyConfirmArchiveIds: Set<Int>,
    isLoading: Boolean,
    isRefreshing: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    errorMessage: String?,
    busyItemIds: Set<Int>,
    canClearHistory: Boolean,
    isClearingHistory: Boolean,
    is24Hour: Boolean,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onRequestDelete: (QueueItem) -> Unit,
    onRequestClearHistory: () -> Unit,
    canConfirmOutcome: (PendingOutcomeConfirm) -> Boolean,
    onConfirmGood: (PendingOutcomeConfirm) -> Unit,
    onRequestReject: (PendingOutcomeConfirm) -> Unit,
) {
    when {
        isLoading -> LoadingState(message = "Loading history…")
        errorMessage != null && items.isEmpty() -> ErrorState(message = errorMessage, onRetry = onRetry)
        else -> PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            if (items.isEmpty()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                ) {
                    item(key = "empty-history") {
                        EmptyState(
                            icon = Icons.Rounded.History,
                            title = "No queue history",
                            subtitle = "Finished, cancelled, and failed queue items appear here.",
                            modifier = Modifier.fillParentMaxSize(),
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (canClearHistory) {
                        item(key = "history-header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(
                                    onClick = onRequestClearHistory,
                                    enabled = !isClearingHistory,
                                ) {
                                    if (isClearingHistory) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteSweep,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text(text = "Clear history")
                                }
                            }
                        }
                    }
                    items(
                        items = items,
                        key = { "history-${it.id}" },
                    ) { item ->
                        val canDelete = queueCanModifyOwned(
                            me = currentUser,
                            all = Permissions.QUEUE_DELETE_ALL,
                            own = Permissions.QUEUE_DELETE_OWN,
                            createdById = item.createdById,
                            authMode = authMode,
                        )
                        val itemConfirm = resolveItemOutcomeConfirm(
                            item = item,
                            pendingByArchiveId = pendingConfirmByArchiveId,
                            confirmedArchiveIds = confirmedArchiveIds,
                        )?.takeIf(canConfirmOutcome)
                        HistoryQueueCard(
                            session = session,
                            item = item,
                            printerName = item.printerId?.let { printersById[it]?.name ?: item.printerName ?: "Printer #$it" }
                                ?: item.printerName
                                ?: item.targetModel?.let { "Any $it" },
                            isBusy = item.id in busyItemIds,
                            canDelete = canDelete,
                            is24Hour = is24Hour,
                            onDelete = { onRequestDelete(item) },
                            awaitingOutcomeConfirm = itemConfirm != null,
                            isConfirmBusy = itemConfirm != null && itemConfirm.archiveId in busyConfirmArchiveIds,
                            onConfirmGood = { itemConfirm?.let(onConfirmGood) },
                            onConfirmFailed = { itemConfirm?.let(onRequestReject) },
                        )
                    }
                    if (hasMore) {
                        item(key = "history-load-more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                OutlinedButton(
                                    onClick = onLoadMore,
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

@Composable
private fun HistoryQueueCard(
    session: Session,
    item: QueueItem,
    printerName: String?,
    isBusy: Boolean,
    canDelete: Boolean,
    is24Hour: Boolean,
    onDelete: () -> Unit,
    awaitingOutcomeConfirm: Boolean = false,
    isConfirmBusy: Boolean = false,
    onConfirmGood: () -> Unit = {},
    onConfirmFailed: () -> Unit = {},
) {
    val thumbUrl = remember(session, item.archiveId, item.archiveDeleted, item.archiveThumbnail, item.libraryFileId, item.libraryFileThumbnail) {
        queueThumbnailUrl(session, item)
    }
    val timestamp = remember(item.completedAt, item.startedAt, item.createdAt, is24Hour) {
        queueFormatTimestamp(item.completedAt ?: item.startedAt ?: item.createdAt, is24Hour)
    }
    val colorScheme = MaterialTheme.colorScheme

    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            QueueThumbnail(
                session = session,
                url = thumbUrl,
                contentDescription = item.displayName,
                sizeDp = 52,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    StatusChip(
                        label = queueStatusLabel(item.statusKind),
                        color = queueStatusColor(item.statusKind, colorScheme),
                    )
                }
                val details = buildList {
                    printerName?.takeIf { it.isNotBlank() }?.let(::add)
                    item.printTimeSeconds?.takeIf { it > 0 }?.let {
                        add(DateTimeUtils.formatDurationSeconds(it.toLong()))
                    }
                    item.filamentUsedGrams?.let { add(queueFormatGrams(it)) }
                }.joinToString(" · ")
                if (details.isNotEmpty()) {
                    Text(
                        text = details,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (timestamp != null) {
                    Text(
                        text = timestamp,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                if (!item.errorMessage.isNullOrBlank()) {
                    Text(
                        text = item.errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (canDelete) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Delete history entry",
                            tint = colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            }
            if (awaitingOutcomeConfirm) {
                OutcomeConfirmButtons(
                    busy = isConfirmBusy,
                    onConfirmGood = onConfirmGood,
                    onRequestReject = onConfirmFailed,
                )
            }
        }
    }
}

@Composable
private fun QueueThumbnail(
    session: Session?,
    url: String?,
    contentDescription: String,
    sizeDp: Int = 64,
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Print,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size((sizeDp * 0.42f).dp),
        )
        val isPreview = LocalInspectionMode.current
        val context = LocalContext.current
        val previewLoader = remember(isPreview, context) {
            if (isPreview) ImageLoader.Builder(context).build() else null
        }
        val activeLoader = session?.imageLoader ?: previewLoader
        if (!url.isNullOrBlank() && activeLoader != null) {
            AsyncImage(
                model = url,
                contentDescription = contentDescription,
                imageLoader = activeLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun SmallMetaPill(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun StartPrinterPickerDialog(
    item: QueueItem,
    printers: List<Printer>,
    onDismiss: () -> Unit,
    onSelectPrinter: (Int) -> Unit,
) {
    var selectedId by remember(printers) { mutableStateOf(printers.firstOrNull()?.id) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Select printer") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Assign and start \"${item.displayName}\":",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                printers.forEach { printer ->
                    val compatible = FilamentMapping.isGcodeCompatible(item.slicedForModel, printer.model)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedId = printer.id }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedId == printer.id,
                            onClick = { selectedId = printer.id },
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = printer.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = buildList {
                                printer.model?.takeIf { it.isNotBlank() }?.let(::add)
                                if (!compatible) add("Different model")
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
        },
        confirmButton = {
            TextButton(
                onClick = { selectedId?.let(onSelectPrinter) },
                enabled = selectedId != null,
            ) {
                Text(text = "Start")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}

@Composable
private fun EditQueueItemDialog(
    item: QueueItem,
    printers: List<Printer>,
    onDismiss: () -> Unit,
    onSave: (QueueUpdateRequest) -> Unit,
) {
    val initialTarget = remember(item.printerId, item.targetModel) {
        when {
            item.printerId != null -> AssignmentTarget.SpecificPrinter(item.printerId)
            !item.targetModel.isNullOrBlank() -> AssignmentTarget.AnyModel(item.targetModel)
            else -> AssignmentTarget.Unassigned
        }
    }
    val models = remember(printers, item.targetModel) {
        buildList {
            item.targetModel?.takeIf { it.isNotBlank() }?.let(::add)
            printers.mapNotNull { it.model?.trim()?.takeIf { m -> m.isNotEmpty() } }.forEach(::add)
        }.distinct().sorted()
    }

    var target by remember(item.id) { mutableStateOf(initialTarget) }
    var manualStart by remember(item.id) { mutableStateOf(item.manualStart) }
    var requirePreviousSuccess by remember(item.id) { mutableStateOf(item.requirePreviousSuccess) }
    var autoOffAfter by remember(item.id) { mutableStateOf(item.autoOffAfter) }
    var useAms by remember(item.id) { mutableStateOf(item.useAms) }
    var timelapse by remember(item.id) { mutableStateOf(item.timelapse) }
    var confirmOutcome by remember(item.id) { mutableStateOf(item.confirmOutcome) }
    var bedLevelling by remember(item.id) { mutableStateOf(item.bedLevelling) }
    var flowCali by remember(item.id) { mutableStateOf(item.flowCali) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Edit queued job") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Target printer",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TargetOptionRow(
                    label = "Unassigned",
                    subtitle = null,
                    warning = false,
                    selected = target == AssignmentTarget.Unassigned,
                    onClick = { target = AssignmentTarget.Unassigned },
                )
                printers.forEach { printer ->
                    val compatible = FilamentMapping.isGcodeCompatible(item.slicedForModel, printer.model)
                    val subtitle = buildList {
                        printer.model?.takeIf { it.isNotBlank() }?.let(::add)
                        if (!compatible) add("Different model")
                    }.joinToString(" · ").takeIf { it.isNotEmpty() }
                    TargetOptionRow(
                        label = printer.name,
                        subtitle = subtitle,
                        warning = !compatible,
                        selected = target == AssignmentTarget.SpecificPrinter(printer.id),
                        onClick = { target = AssignmentTarget.SpecificPrinter(printer.id) },
                    )
                }
                models.forEach { model ->
                    val compatible = FilamentMapping.isGcodeCompatible(item.slicedForModel, model)
                    TargetOptionRow(
                        label = "Any $model",
                        subtitle = if (compatible) null else "Different model",
                        warning = !compatible,
                        selected = target == AssignmentTarget.AnyModel(model),
                        onClick = { target = AssignmentTarget.AnyModel(model) },
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = "Options",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OptionSwitchRow("Manual start", manualStart) { manualStart = it }
                OptionSwitchRow("Require previous success", requirePreviousSuccess) { requirePreviousSuccess = it }
                OptionSwitchRow("Use AMS", useAms) { useAms = it }
                OptionSwitchRow("Timelapse", timelapse) { timelapse = it }
                OptionSwitchRow("Auto power off after", autoOffAfter) { autoOffAfter = it }
                OptionSwitchRow("Confirm outcome", confirmOutcome) { confirmOutcome = it }

                TriStateCalibrationRow("Bed levelling", bedLevelling) { bedLevelling = it }
                TriStateCalibrationRow("Flow calibration", flowCali) { flowCali = it }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val targetChanged = target != initialTarget
                    val currentTarget = target
                    val request = QueueUpdateRequest(
                        printerId = if (targetChanged && currentTarget is AssignmentTarget.SpecificPrinter) {
                            currentTarget.printerId
                        } else {
                            null
                        },
                        clearPrinterId = targetChanged &&
                            currentTarget !is AssignmentTarget.SpecificPrinter &&
                            item.printerId != null,
                        targetModel = if (targetChanged && currentTarget is AssignmentTarget.AnyModel) {
                            currentTarget.model
                        } else {
                            null
                        },
                        // Server rejects sending both printer_id and target_model (400).
                        clearTargetModel = targetChanged &&
                            (currentTarget is AssignmentTarget.SpecificPrinter ||
                                (currentTarget is AssignmentTarget.Unassigned && !item.targetModel.isNullOrBlank())),
                        manualStart = manualStart.takeIf { it != item.manualStart },
                        requirePreviousSuccess = requirePreviousSuccess.takeIf { it != item.requirePreviousSuccess },
                        autoOffAfter = autoOffAfter.takeIf { it != item.autoOffAfter },
                        useAms = useAms.takeIf { it != item.useAms },
                        timelapse = timelapse.takeIf { it != item.timelapse },
                        confirmOutcome = confirmOutcome.takeIf { it != item.confirmOutcome },
                        bedLevelling = bedLevelling.takeIf { it != item.bedLevelling },
                        flowCali = flowCali.takeIf { it != item.flowCali },
                    )
                    onSave(request)
                },
            ) {
                Text(text = "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}

@Composable
private fun TargetOptionRow(
    label: String,
    subtitle: String?,
    warning: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun OptionSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun TriStateCalibrationRow(
    label: String,
    value: String?,
    onChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("auto" to "Auto", "on" to "On", "off" to "Off").forEach { (wire, caption) ->
                FilterChip(
                    selected = value == wire,
                    onClick = { onChange(wire) },
                    label = { Text(text = caption) },
                )
            }
        }
    }
}

internal fun queueThumbnailUrl(session: Session, item: QueueItem): String? = when {
    item.archiveId != null && !item.archiveDeleted && !item.archiveThumbnail.isNullOrBlank() ->
        session.archive.thumbnailUrl(item.archiveId)
    item.libraryFileId != null && !item.libraryFileThumbnail.isNullOrBlank() ->
        session.files.thumbnailUrl(item.libraryFileId)
    else -> null
}

private fun parseSwatchList(raw: String?): List<String> {
    if (raw.isNullOrBlank()) return emptyList()
    return raw.split(',')
        .map { it.trim() }
        .filter { parseFilamentColor(it) != null }
        .take(5)
}

internal fun queueStatusLabel(status: QueueItemStatusKind): String = when (status) {
    QueueItemStatusKind.PENDING -> "Pending"
    QueueItemStatusKind.SCHEDULED -> "Scheduled"
    QueueItemStatusKind.PRINTING -> "Printing"
    QueueItemStatusKind.PAUSED -> "Paused"
    QueueItemStatusKind.COMPLETED -> "Completed"
    QueueItemStatusKind.CANCELLED -> "Cancelled"
    QueueItemStatusKind.FAILED -> "Failed"
    QueueItemStatusKind.SKIPPED -> "Skipped"
    QueueItemStatusKind.UNKNOWN -> "Unknown"
}

internal fun queueStatusColor(status: QueueItemStatusKind, colorScheme: ColorScheme): Color = when (status) {
    QueueItemStatusKind.PRINTING -> QUEUE_COLOR_SUCCESS
    QueueItemStatusKind.PAUSED -> QUEUE_COLOR_WARNING
    QueueItemStatusKind.PENDING -> colorScheme.primary
    QueueItemStatusKind.SCHEDULED -> colorScheme.tertiary
    QueueItemStatusKind.COMPLETED -> QUEUE_COLOR_SUCCESS
    QueueItemStatusKind.FAILED -> colorScheme.error
    QueueItemStatusKind.CANCELLED,
    QueueItemStatusKind.SKIPPED,
    QueueItemStatusKind.UNKNOWN,
    -> colorScheme.outline
}

internal fun queueFormatGrams(grams: Double): String = if (grams >= 100.0) {
    String.format(Locale.US, "%.0f g", grams)
} else {
    String.format(Locale.US, "%.1f g", grams)
}

internal fun queueFormatTimestamp(iso: String?, is24Hour: Boolean): String? {
    val millis = DateTimeUtils.parseUtcEpochMillis(iso) ?: return null
    return DateTimeUtils.formatShortDateTime(millis, is24Hour = is24Hour)
}

internal fun queueFormatError(error: Throwable, fallback: String): String {
    if (error !is ApiException) {
        return error.message?.takeIf { it.isNotBlank() } ?: fallback
    }
    error.detail?.takeIf { it.isNotBlank() }?.let { return it }
    return when (error.code) {
        ApiErrorCode.UNAUTHORIZED -> "Session expired. Please sign in again."
        ApiErrorCode.FORBIDDEN -> "You do not have permission for this action."
        ApiErrorCode.NOT_FOUND, ApiErrorCode.ROUTE_ABSENT -> "Not supported by this server."
        ApiErrorCode.TOO_MANY_ATTEMPTS -> "Too many requests. Try again shortly."
        ApiErrorCode.CONFLICT -> "Action conflicted with current queue state."
        ApiErrorCode.NETWORK -> "Network error. Check server connection."
        ApiErrorCode.EDGE_ACCESS_REQUIRED, ApiErrorCode.EDGE_ACCESS_REJECTED -> "Edge authentication required."
        ApiErrorCode.BAD_CERTIFICATE, ApiErrorCode.CLIENT_CERT_REFUSED -> "TLS certificate error."
        else -> fallback
    }
}

private fun resolveItemOutcomeConfirm(
    item: QueueItem,
    pendingByArchiveId: Map<Int, PendingOutcomeConfirm>,
    confirmedArchiveIds: Set<Int>,
): PendingOutcomeConfirm? {
    val archiveId = item.archiveId ?: return null
    if (archiveId in confirmedArchiveIds) return null
    pendingByArchiveId[archiveId]?.let { return it }
    val raw = item.rawMap ?: return null
    val requested = raw["confirm_requested"].asBoolOrNull() ?: return null
    if (!requested) return null
    if (raw["user_verdict"].asNonBlankString() != null) return null
    return PendingOutcomeConfirm(
        archiveId = archiveId,
        printName = item.displayName,
        printerId = item.printerId,
        createdById = item.createdById,
    )
}

private fun queueCanModifyOwned(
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

private fun queueCanStart(
    me: CurrentUser?,
    item: QueueItem,
    authMode: AuthMode,
): Boolean {
    if (authMode == AuthMode.API_KEY) {
        return me?.can(Permissions.QUEUE_UPDATE_ALL, authMode) ?: true
    }
    if (me == null || me.can(Permissions.QUEUE_UPDATE_ALL, authMode)) return true
    if (!me.can(Permissions.QUEUE_UPDATE_OWN, authMode)) return false
    return item.createdById == me.id || (item.createdById == null && item.printerId != null)
}
