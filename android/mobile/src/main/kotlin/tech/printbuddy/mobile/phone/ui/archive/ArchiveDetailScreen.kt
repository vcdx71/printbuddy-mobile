package tech.printbuddy.mobile.phone.ui.archive

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MergeType
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import java.util.Locale
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.ArchiveItem
import tech.printbuddy.mobile.phone.data.model.ArchiveReprintRequest
import tech.printbuddy.mobile.phone.data.model.FilamentMapping
import tech.printbuddy.mobile.phone.data.model.PlateInfo
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.WsEvent
import tech.printbuddy.mobile.phone.data.repo.ArchiveRepository
import tech.printbuddy.mobile.phone.data.repo.No3mfWarning
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.FilamentSwatch
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.MetricTile
import tech.printbuddy.mobile.phone.ui.common.SectionHeader
import tech.printbuddy.mobile.phone.ui.common.StatusChip
import tech.printbuddy.mobile.phone.ui.common.parseFilamentColor

private const val MAX_REPRINT_QUANTITY = 99

private data class ArchiveDetailSnapshot(
    val archive: ArchiveItem,
    val printers: List<Printer>?,
    val plates: List<PlateInfo>,
    val currency: String?,
    val no3mfWarning: No3mfWarning,
)

private data class MetricEntry(
    val label: String,
    val value: String,
    val icon: ImageVector,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ArchiveDetailScreen(
    session: Session,
    archiveId: Int,
    currentUser: CurrentUser?,
    onBack: () -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val authMode = session.profile.authMode

    var archive by remember { mutableStateOf<ArchiveItem?>(null) }
    var printers by remember { mutableStateOf<List<Printer>>(emptyList()) }
    var plates by remember { mutableStateOf<List<PlateInfo>>(emptyList()) }
    var currency by remember { mutableStateOf<String?>(null) }
    var no3mfWarning by remember { mutableStateOf(No3mfWarning.NONE) }
    var no3mfDismissed by remember(session, archiveId) { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var isTogglingFavorite by remember { mutableStateOf(false) }
    var isOpeningTimelapse by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var showReprintDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var overflowMenuExpanded by remember { mutableStateOf(false) }
    var showRunsAndMediaDialog by remember { mutableStateOf(false) }
    var showMergeDialog by remember { mutableStateOf(false) }
    var showTimelapseToolsDialog by remember { mutableStateOf(false) }
    var wsReloadNonce by remember { mutableIntStateOf(0) }

    // Draft fields restricted strictly to ArchiveUpdateRequest (verdict, failure_reason, filament_used_grams).
    var draftVerdict by remember { mutableStateOf<String?>(null) }
    var draftFailureReason by remember { mutableStateOf("") }
    var draftFilamentText by remember { mutableStateOf("") }

    fun syncDrafts(item: ArchiveItem) {
        draftVerdict = item.userVerdict?.trim()?.lowercase(Locale.US)?.takeIf { it == "good" || it == "reject" }
        draftFailureReason = item.failureReason.orEmpty()
        draftFilamentText = item.filamentUsedGrams?.let(::formatEditableNumber).orEmpty()
    }

    fun showMessage(message: String) {
        scope.launch { snackbarHostState.showSnackbar(message) }
    }

    suspend fun loadDetail(initial: Boolean = false, silent: Boolean = false, resetDrafts: Boolean = false) {
        when {
            silent -> Unit
            initial -> isLoading = true
            else -> isRefreshing = true
        }
        try {
            val snapshot = withContext(Dispatchers.IO) {
                coroutineScope {
                    val archiveDeferred = async { session.archive.get(archiveId) }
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
                    val platesDeferred = async { session.archive.getPlates(archiveId).plates }
                    val currencyDeferred = async {
                        try {
                            session.extras.getSettings().currency
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.isUnauthorized || e.isEdgeAccessError) throw e
                            null
                        }
                    }
                    val no3mfDeferred = async {
                        try {
                            session.archive.getNo3mfWarning()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: ApiException) {
                            if (e.isRouteAbsent) {
                                No3mfWarning.NONE
                            } else if (e.isUnauthorized || e.isEdgeAccessError) {
                                throw e
                            } else {
                                No3mfWarning.NONE
                            }
                        }
                    }
                    ArchiveDetailSnapshot(
                        archive = archiveDeferred.await(),
                        printers = printersDeferred.await(),
                        plates = platesDeferred.await(),
                        currency = currencyDeferred.await(),
                        no3mfWarning = no3mfDeferred.await(),
                    )
                }
            }
            val wasNull = archive == null
            archive = snapshot.archive
            snapshot.printers?.let { printers = it }
            plates = snapshot.plates
            if (snapshot.currency != null) currency = snapshot.currency
            no3mfWarning = snapshot.no3mfWarning
            if (wasNull || resetDrafts) syncDrafts(snapshot.archive)
            errorMessage = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = archiveFormatError(e, "Failed to load archive")
            if (archive == null) {
                errorMessage = message
            } else if (!silent) {
                showMessage(message)
            }
        } finally {
            if (!silent) {
                isLoading = false
                isRefreshing = false
            }
        }
    }

    LaunchedEffect(session, archiveId) {
        loadDetail(initial = true, resetDrafts = true)
    }

    LaunchedEffect(session.ws, archiveId) {
        session.ws.events.collect { event ->
            if (event is WsEvent.ArchiveUpdated && event.archiveId == archiveId) {
                wsReloadNonce++
            }
        }
    }

    LaunchedEffect(wsReloadNonce) {
        if (wsReloadNonce > 0) {
            delay(400L)
            loadDetail(silent = true, resetDrafts = false)
        }
    }

    val currentArchive = archive
    val canUpdate = remember(currentUser, currentArchive?.createdById, authMode) {
        archiveCanModifyOwned(
            me = currentUser,
            all = Permissions.ARCHIVES_UPDATE_ALL,
            own = Permissions.ARCHIVES_UPDATE_OWN,
            createdById = currentArchive?.createdById,
            authMode = authMode,
        )
    }
    val canReprint = remember(currentUser, currentArchive?.createdById, authMode) {
        archiveCanModifyOwned(
            me = currentUser,
            all = Permissions.ARCHIVES_REPRINT_ALL,
            own = Permissions.ARCHIVES_REPRINT_OWN,
            createdById = currentArchive?.createdById,
            authMode = authMode,
        )
    }
    val canDelete = remember(currentUser, authMode) {
        currentUser == null || currentUser.can(Permissions.ARCHIVES_DELETE_ALL, authMode)
    }
    val canMerge = remember(currentUser, authMode) {
        archiveCanMerge(currentUser, authMode)
    }

    fun openTimelapse(item: ArchiveItem, runId: Int? = null) {
        if (isOpeningTimelapse) return
        scope.launch {
            isOpeningTimelapse = true
            try {
                val (url, headers) = withContext(Dispatchers.IO) {
                    session.archive.authorizedTimelapseUrl(item.id, runId = runId)
                }
                val uri = Uri.parse(url)
                val scheme = uri.scheme?.lowercase(Locale.US)
                if (url.isBlank() || (scheme != "http" && scheme != "https")) {
                    showMessage("Timelapse URL is unavailable")
                    return@launch
                }
                // Never forward API keys or edge cookies into cross-app intents.
                val needsExternalAuth = headers.isNotEmpty()
                val launched = tryStartExternalUrl(context, uri, preferVideo = !needsExternalAuth)
                if (!launched) {
                    showMessage("No app available to open timelapse")
                } else if (needsExternalAuth) {
                    val hint = if (authMode == AuthMode.API_KEY) {
                        "Opened timelapse URL; sign in to Printbuddy if prompted (API keys are not sent to external apps)."
                    } else {
                        "Opened timelapse URL; sign in if authentication is required."
                    }
                    showMessage(hint)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(archiveFormatError(e, "Failed to open timelapse"))
            } finally {
                isOpeningTimelapse = false
            }
        }
    }

    fun toggleFavorite(item: ArchiveItem) {
        if (isTogglingFavorite) return
        scope.launch {
            isTogglingFavorite = true
            try {
                val updated = withContext(Dispatchers.IO) {
                    session.archive.toggleFavorite(item.id)
                }
                archive = updated
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(archiveFormatError(e, "Failed to update favorite"))
            } finally {
                isTogglingFavorite = false
            }
        }
    }

    fun saveEdits(item: ArchiveItem) {
        if (isSaving) return
        val trimmedGrams = draftFilamentText.trim()
        val parsedGrams = if (trimmedGrams.isEmpty()) {
            null
        } else {
            val normalized = if ('.' !in trimmedGrams) trimmedGrams.replace(',', '.') else trimmedGrams
            normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
        }
        if (trimmedGrams.isNotEmpty() && (parsedGrams == null || parsedGrams !in 0.0..ArchiveRepository.MAX_FILAMENT_GRAMS)) {
            showMessage("Enter filament weight between 0 and 100000 g")
            return
        }
        val origVerdict = item.userVerdict?.trim()?.lowercase(Locale.US)?.takeIf { it == "good" || it == "reject" }
        val trimmedReason = draftFailureReason.trim()
        val origReason = item.failureReason?.trim().orEmpty()
        val verdictChanged = draftVerdict != origVerdict
        val reasonChanged = trimmedReason != origReason
        val gramsChanged = !sameOptionalDouble(item.filamentUsedGrams, parsedGrams)
        if (!verdictChanged && !reasonChanged && !gramsChanged) return

        scope.launch {
            isSaving = true
            try {
                var latest = item
                var allApplied = true
                if (verdictChanged || reasonChanged) {
                    val res = withContext(Dispatchers.IO) {
                        session.archive.setVerdict(
                            archiveId = item.id,
                            verdict = draftVerdict,
                            failureReason = trimmedReason.takeIf { it.isNotEmpty() },
                            clearFailureReason = trimmedReason.isEmpty() && origReason.isNotEmpty(),
                        )
                    }
                    latest = res.archive
                    if (!res.applied) allApplied = false
                }
                if (gramsChanged) {
                    val res = withContext(Dispatchers.IO) {
                        session.archive.setFilamentGrams(
                            archiveId = item.id,
                            grams = parsedGrams,
                        )
                    }
                    latest = res.archive
                    if (!res.applied) allApplied = false
                }
                archive = latest
                syncDrafts(latest)
                showMessage(if (allApplied) "Saved changes" else "Server did not apply all changes")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(archiveFormatError(e, "Failed to save changes"))
            } finally {
                isSaving = false
            }
        }
    }

    fun deleteArchive(item: ArchiveItem) {
        if (isDeleting) return
        scope.launch {
            isDeleting = true
            try {
                withContext(Dispatchers.IO) {
                    session.archive.delete(item.id, purgeStats = false)
                }
                onBack()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showMessage(archiveFormatError(e, "Failed to delete archive"))
                isDeleting = false
            }
        }
    }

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
                title = {
                    Text(
                        text = currentArchive?.displayName ?: "Archive",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    if (currentArchive != null && canUpdate) {
                        IconButton(
                            onClick = { toggleFavorite(currentArchive) },
                            enabled = !isTogglingFavorite,
                        ) {
                            Icon(
                                imageVector = if (currentArchive.isFavorite) {
                                    Icons.Rounded.Star
                                } else {
                                    Icons.Rounded.StarOutline
                                },
                                contentDescription = if (currentArchive.isFavorite) {
                                    "Remove from favorites"
                                } else {
                                    "Add to favorites"
                                },
                                tint = if (currentArchive.isFavorite) {
                                    ARCHIVE_COLOR_WARNING
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                    IconButton(
                        onClick = { scope.launch { loadDetail(resetDrafts = true) } },
                        enabled = !isLoading && !isRefreshing,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                    if (currentArchive != null) {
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
                                DropdownMenuItem(
                                    text = { Text("Runs & media") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Rounded.History,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        overflowMenuExpanded = false
                                        showRunsAndMediaDialog = true
                                    },
                                )
                                if (currentArchive.hasTimelapse) {
                                    DropdownMenuItem(
                                        text = { Text("Timelapse tools") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Tune,
                                                contentDescription = null,
                                            )
                                        },
                                        onClick = {
                                            overflowMenuExpanded = false
                                            showTimelapseToolsDialog = true
                                        },
                                    )
                                }
                                if (canMerge) {
                                    DropdownMenuItem(
                                        text = { Text("Merge archive") },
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
                            }
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                isLoading -> LoadingState(message = "Loading archive…")
                errorMessage != null && currentArchive == null -> ErrorState(
                    message = errorMessage.orEmpty(),
                    onRetry = { scope.launch { loadDetail(initial = true, resetDrafts = true) } },
                )
                currentArchive == null -> EmptyState(
                    icon = Icons.Rounded.Inventory2,
                    title = "Archive not found",
                    actionLabel = "Back",
                    onAction = onBack,
                )
                else -> {
                    val mediaUrls = remember(session, currentArchive.id, currentArchive.hasThumbnail, currentArchive.photos) {
                        buildList {
                            if (currentArchive.hasThumbnail) add(session.archive.thumbnailUrl(currentArchive.id))
                            currentArchive.photos.forEach { filename ->
                                add(session.archive.photoUrl(currentArchive.id, filename))
                            }
                        }.distinct()
                    }
                    val printerLabel = remember(printers, currentArchive.printerId, currentArchive.slicedForModel) {
                        currentArchive.printerId?.let { pid ->
                            printers.firstOrNull { it.id == pid }?.name ?: "Printer #$pid"
                        } ?: currentArchive.slicedForModel ?: "—"
                    }
                    val metrics = remember(currentArchive, printerLabel, currency, is24Hour) {
                        buildMetrics(currentArchive, printerLabel, currency, is24Hour)
                    }
                    val origVerdict = currentArchive.userVerdict?.trim()?.lowercase(Locale.US)
                        ?.takeIf { it == "good" || it == "reject" }
                    val trimmedGrams = draftFilamentText.trim()
                    val parsedGrams = if (trimmedGrams.isEmpty()) {
                        null
                    } else {
                        val normalized = if ('.' !in trimmedGrams) trimmedGrams.replace(',', '.') else trimmedGrams
                        normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
                    }
                    val gramsValid = trimmedGrams.isEmpty() ||
                        (parsedGrams != null && parsedGrams in 0.0..ArchiveRepository.MAX_FILAMENT_GRAMS)
                    val isDirty = draftVerdict != origVerdict ||
                        draftFailureReason.trim() != currentArchive.failureReason?.trim().orEmpty() ||
                        (gramsValid && !sameOptionalDouble(currentArchive.filamentUsedGrams, parsedGrams))

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        item(key = "gallery") {
                            ArchiveMediaGallery(
                                session = session,
                                urls = mediaUrls,
                                contentDescription = currentArchive.displayName,
                            )
                        }

                        item(key = "header") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = currentArchive.displayName,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (currentArchive.filename.isNotBlank() &&
                                    currentArchive.filename != currentArchive.displayName
                                ) {
                                    Text(
                                        text = currentArchive.filename,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    StatusChip(
                                        label = archiveStatusLabel(currentArchive.status),
                                        color = archiveStatusColor(currentArchive.status, MaterialTheme.colorScheme),
                                    )
                                    currentArchive.userVerdict?.takeIf { it.isNotBlank() }?.let { verdict ->
                                        VerdictBadge(verdict = verdict)
                                    }
                                    currentArchive.plateId?.takeIf { it > 1 }?.let { plate ->
                                        ReadOnlyTag("Plate $plate")
                                    }
                                    currentArchive.projectName?.takeIf { it.isNotBlank() }?.let { project ->
                                        ReadOnlyTag(project)
                                    }
                                }
                                currentArchive.designer?.takeIf { it.isNotBlank() }?.let { designer ->
                                    Text(
                                        text = "Designer: $designer",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        if (no3mfWarning.hasFallback && !no3mfDismissed) {
                            item(key = "no-3mf-warning") {
                                No3mfWarningBanner(
                                    warning = no3mfWarning,
                                    onDismiss = { no3mfDismissed = true },
                                )
                            }
                        }

                        if (!currentArchive.failureReason.isNullOrBlank() &&
                            (isFailedStatus(currentArchive.status) || currentArchive.userVerdict == "reject")
                        ) {
                            item(key = "failure-reason") {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "Failure reason",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                            Text(
                                                text = currentArchive.failureReason,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "actions") {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (canReprint) {
                                    Button(
                                        onClick = { showReprintDialog = true },
                                        enabled = !isDeleting,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Replay,
                                            contentDescription = null,
                                            modifier = Modifier.size(ButtonDefaults.IconSize),
                                        )
                                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                        Text(text = "Reprint")
                                    }
                                }
                                if (currentArchive.hasTimelapse) {
                                    FilledTonalButton(
                                        onClick = { openTimelapse(currentArchive) },
                                        enabled = !isOpeningTimelapse && !isDeleting,
                                    ) {
                                        if (isOpeningTimelapse) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Movie,
                                                contentDescription = null,
                                                modifier = Modifier.size(ButtonDefaults.IconSize),
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                        Text(text = "Timelapse")
                                    }
                                }
                                OutlinedButton(
                                    onClick = { showRunsAndMediaDialog = true },
                                    enabled = !isDeleting,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        modifier = Modifier.size(ButtonDefaults.IconSize),
                                    )
                                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                    Text(text = "Runs & media")
                                }
                                if (canDelete) {
                                    OutlinedButton(
                                        onClick = { showDeleteConfirm = true },
                                        enabled = !isDeleting,
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MaterialTheme.colorScheme.error,
                                        ),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                                    ) {
                                        if (isDeleting) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Delete,
                                                contentDescription = null,
                                                modifier = Modifier.size(ButtonDefaults.IconSize),
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                        Text(text = "Delete")
                                    }
                                }
                            }
                        }

                        item(key = "metrics-section") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SectionHeader(title = "Details")
                                metrics.chunked(2).forEach { pair ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        pair.forEach { entry ->
                                            MetricTile(
                                                label = entry.label,
                                                value = entry.value,
                                                icon = entry.icon,
                                                modifier = Modifier.weight(1f),
                                            )
                                        }
                                        if (pair.size == 1) {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }

                        if (plates.size > 1) {
                            item(key = "plates-section") {
                                OutlinedCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = "Plates (${plates.size})",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        plates.forEach { plate ->
                                            val thumbUrl = remember(session, plate.index, plate.thumbnailUrl) {
                                                session.archive.plateThumbnailUrl(plate)
                                            }
                                            val title = plate.name?.trim()?.takeIf { it.isNotEmpty() }
                                                ?.let { "Plate ${plate.index}: $it" }
                                                ?: "Plate ${plate.index}"
                                            val meta = buildList {
                                                if (plate.objectCount > 0) {
                                                    add(
                                                        "${plate.objectCount} " +
                                                            if (plate.objectCount == 1) "object" else "objects",
                                                    )
                                                }
                                                plate.printTimeSeconds?.takeIf { it > 0 }?.let {
                                                    add(DateTimeUtils.formatDurationSeconds(it.toLong()))
                                                }
                                                plate.filamentUsedGrams?.takeIf { it > 0.0 }?.let {
                                                    add(archiveFormatGrams(it))
                                                }
                                                plate.bedType?.takeIf { it.isNotBlank() }?.let(::add)
                                            }.joinToString(" · ")
                                            val swatches = remember(plate.filaments) {
                                                plate.filaments
                                                    .filter { it.usedInPlate }
                                                    .ifEmpty { plate.filaments }
                                                    .mapNotNull { it.color?.takeIf { c -> parseFilamentColor(c) != null } }
                                                    .distinct()
                                                    .take(6)
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                PlateThumbnail(
                                                    url = thumbUrl,
                                                    imageLoader = session.imageLoader,
                                                    contentDescription = title,
                                                    size = 48.dp,
                                                )
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                                ) {
                                                    Text(
                                                        text = title,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    if (meta.isNotEmpty()) {
                                                        Text(
                                                            text = meta,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    if (swatches.isNotEmpty()) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                                            swatches.forEach { FilamentSwatch(hex = it, size = 12.dp) }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (currentArchive.filamentSlots.isNotEmpty()) {
                            item(key = "filaments-section") {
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
                                            text = "Filaments used",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        currentArchive.filamentSlots.forEach { slot ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                FilamentSwatch(hex = slot.color, size = 18.dp)
                                                Text(
                                                    text = "Slot ${slot.slotId}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                Text(
                                                    text = slot.type ?: "Unknown",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    modifier = Modifier.weight(1f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                slot.usedGrams?.let { grams ->
                                                    Text(
                                                        text = archiveFormatGrams(grams),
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

                        if (canUpdate) {
                            item(key = "edit-section") {
                                OutlinedCard(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text(
                                            text = "Edit record",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = "Outcome verdict",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                FilterChip(
                                                    selected = draftVerdict == null,
                                                    onClick = { draftVerdict = null },
                                                    label = { Text("None") },
                                                )
                                                FilterChip(
                                                    selected = draftVerdict == "good",
                                                    onClick = { draftVerdict = "good" },
                                                    label = { Text("Good") },
                                                )
                                                FilterChip(
                                                    selected = draftVerdict == "reject",
                                                    onClick = { draftVerdict = "reject" },
                                                    label = { Text("Rejected") },
                                                )
                                            }
                                        }

                                        val showReasonField = draftVerdict == "reject" ||
                                            draftFailureReason.isNotBlank() ||
                                            isFailedStatus(currentArchive.status)
                                        if (showReasonField) {
                                            OutlinedTextField(
                                                value = draftFailureReason,
                                                onValueChange = { draftFailureReason = it },
                                                label = { Text("Failure reason") },
                                                placeholder = { Text("Optional") },
                                                modifier = Modifier.fillMaxWidth(),
                                                minLines = 1,
                                                maxLines = 3,
                                            )
                                        }

                                        OutlinedTextField(
                                            value = draftFilamentText,
                                            onValueChange = { draftFilamentText = it },
                                            label = { Text("Filament used (g)") },
                                            placeholder = { Text("Leave blank to clear") },
                                            isError = !gramsValid,
                                            supportingText = if (!gramsValid) {
                                                { Text("Enter a number between 0 and 100000") }
                                            } else {
                                                null
                                            },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            modifier = Modifier.fillMaxWidth(),
                                        )

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End,
                                        ) {
                                            Button(
                                                onClick = { saveEdits(currentArchive) },
                                                enabled = isDirty && gramsValid && !isSaving,
                                            ) {
                                                if (isSaving) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(16.dp),
                                                        strokeWidth = 2.dp,
                                                        color = MaterialTheme.colorScheme.onPrimary,
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Save,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(ButtonDefaults.IconSize),
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                                Text(text = "Save")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (!currentArchive.notes.isNullOrBlank() || currentArchive.tagList.isNotEmpty()) {
                            item(key = "notes-readonly") {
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
                                        if (currentArchive.tagList.isNotEmpty()) {
                                            Text(
                                                text = "Tags",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            FlowRow(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                currentArchive.tagList.forEach { tag ->
                                                    ReadOnlyTag(tag)
                                                }
                                            }
                                        }
                                        if (!currentArchive.notes.isNullOrBlank()) {
                                            Text(
                                                text = "Notes",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Text(
                                                text = currentArchive.notes,
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "nav-bar-spacer") {
                            Spacer(modifier = Modifier.navigationBarsPadding())
                        }
                    }
                }
            }
        }
    }

    if (showReprintDialog && currentArchive != null) {
        ReprintDialog(
            session = session,
            archive = currentArchive,
            printers = printers,
            plates = plates,
            onDismiss = { showReprintDialog = false },
            onConfirm = { request ->
                showReprintDialog = false
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            session.archive.reprint(request)
                        }
                        val result = snackbarHostState.showSnackbar(
                            message = "Added to queue",
                            actionLabel = "View queue",
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            onOpenQueue()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showMessage(archiveFormatError(e, "Failed to add reprint to queue"))
                    }
                }
            },
        )
    }

    if (showDeleteConfirm && currentArchive != null) {
        ConfirmDialog(
            title = "Delete archive?",
            body = "Permanently delete \"${currentArchive.displayName}\"?",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                showDeleteConfirm = false
                deleteArchive(currentArchive)
            },
            onDismiss = { showDeleteConfirm = false },
        )
    }

    if (showRunsAndMediaDialog && currentArchive != null) {
        ArchiveRunsAndMediaDialog(
            session = session,
            archive = currentArchive,
            currency = currency,
            onOpenRunTimelapse = { runId -> openTimelapse(currentArchive, runId = runId) },
            onDismiss = { showRunsAndMediaDialog = false },
        )
    }

    if (showMergeDialog && currentArchive != null && canMerge) {
        ArchiveMergeDialog(
            session = session,
            sourceArchiveId = currentArchive.id,
            onMerged = { outcome ->
                if (currentArchive.id in outcome.absorbedArchiveIds) {
                    showMergeDialog = false
                    onBack()
                } else {
                    scope.launch {
                        loadDetail(silent = true, resetDrafts = false)
                        val msg = if (outcome.skippedGroupCount == 0) {
                            if (outcome.mergedGroupCount == 1) {
                                "Merged 1 duplicate group."
                            } else {
                                "Merged ${outcome.mergedGroupCount} duplicate groups."
                            }
                        } else {
                            "Merged ${outcome.mergedGroupCount}; ${outcome.skippedGroupCount} left out."
                        }
                        showMessage(msg)
                    }
                }
            },
            onDismiss = { showMergeDialog = false },
        )
    }

    if (showTimelapseToolsDialog && currentArchive != null && currentArchive.hasTimelapse) {
        TimelapseToolsDialog(
            session = session,
            archiveId = currentArchive.id,
            canEdit = canUpdate,
            onProcessed = { message ->
                scope.launch {
                    loadDetail(silent = true, resetDrafts = false)
                    showMessage(message)
                }
            },
            onDismiss = { showTimelapseToolsDialog = false },
        )
    }
}

@Composable
private fun ArchiveMediaGallery(
    session: Session,
    urls: List<String>,
    contentDescription: String,
) {
    val colorScheme = MaterialTheme.colorScheme
    if (urls.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Print,
                contentDescription = null,
                tint = colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(44.dp),
            )
        }
        return
    }

    if (urls.size == 1) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = urls[0],
                contentDescription = contentDescription,
                imageLoader = session.imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        return
    }

    val pagerState = rememberPagerState(pageCount = { urls.size })
    val safePage = pagerState.currentPage.coerceIn(0, urls.lastIndex)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colorScheme.surfaceContainerHigh),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                AsyncImage(
                    model = urls[page],
                    contentDescription = "$contentDescription (${page + 1})",
                    imageLoader = session.imageLoader,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp),
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.6f),
            ) {
                Text(
                    text = "${safePage + 1} / ${urls.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(urls.size.coerceAtMost(12)) { index ->
                val active = index == safePage
                Box(
                    modifier = Modifier
                        .size(if (active) 8.dp else 6.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) colorScheme.primary else colorScheme.outlineVariant,
                        ),
                )
            }
        }
    }
}

@Composable
private fun ReadOnlyTag(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun PlateThumbnail(
    url: String?,
    imageLoader: ImageLoader,
    contentDescription: String,
    size: Dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.Layers,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(size * 0.45f),
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = contentDescription,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun ReprintDialog(
    session: Session,
    archive: ArchiveItem,
    printers: List<Printer>,
    plates: List<PlateInfo>,
    onDismiss: () -> Unit,
    onConfirm: (ArchiveReprintRequest) -> Unit,
) {
    var selectedPrinterId by remember(archive.id, printers) {
        mutableStateOf(
            archive.printerId?.takeIf { id -> printers.any { it.id == id } }
                ?: printers.firstOrNull()?.id,
        )
    }
    var selectedPlateId by remember(archive.id, plates) {
        mutableStateOf(archive.plateId ?: plates.firstOrNull()?.index)
    }
    var quantity by remember(archive.id) { mutableIntStateOf(1) }
    var insertAtTop by remember(archive.id) { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Reprint") },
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { selectedPrinterId = null }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = selectedPrinterId == null,
                        onClick = { selectedPrinterId = null },
                    )
                    Text(text = "Unassigned", style = MaterialTheme.typography.bodyMedium)
                }
                printers.forEach { printer ->
                    val compatible = FilamentMapping.isGcodeCompatible(archive.slicedForModel, printer.model)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedPrinterId = printer.id }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selectedPrinterId == printer.id,
                            onClick = { selectedPrinterId = printer.id },
                        )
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

                if (plates.size > 1) {
                    HorizontalDivider()
                    Text(
                        text = "Plate",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        plates.forEach { plate ->
                            val label = plate.name?.trim()?.takeIf { it.isNotEmpty() }
                                ?.let { "Plate ${plate.index}: $it" }
                                ?: "Plate ${plate.index}"
                            val meta = buildList {
                                plate.printTimeSeconds?.takeIf { it > 0 }?.let {
                                    add(DateTimeUtils.formatDurationSeconds(it.toLong()))
                                }
                                plate.filamentUsedGrams?.takeIf { it > 0.0 }?.let {
                                    add(archiveFormatGrams(it))
                                }
                            }.joinToString(" · ")
                            val thumbUrl = remember(session, plate.index, plate.thumbnailUrl) {
                                session.archive.plateThumbnailUrl(plate)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { selectedPlateId = plate.index }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                RadioButton(
                                    selected = selectedPlateId == plate.index,
                                    onClick = { selectedPlateId = plate.index },
                                )
                                PlateThumbnail(
                                    url = thumbUrl,
                                    imageLoader = session.imageLoader,
                                    contentDescription = label,
                                    size = 34.dp,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = label,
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
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { if (quantity > 1) quantity-- },
                        enabled = quantity > 1,
                    ) {
                        Icon(imageVector = Icons.Rounded.Remove, contentDescription = "Decrease quantity")
                    }
                    Text(
                        text = quantity.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    IconButton(
                        onClick = { if (quantity < MAX_REPRINT_QUANTITY) quantity++ },
                        enabled = quantity < MAX_REPRINT_QUANTITY,
                    ) {
                        Icon(imageVector = Icons.Rounded.Add, contentDescription = "Increase quantity")
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { insertAtTop = !insertAtTop },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Insert at top of queue",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = insertAtTop, onCheckedChange = { insertAtTop = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(
                        ArchiveReprintRequest(
                            archiveId = archive.id,
                            printerId = selectedPrinterId,
                            plateId = selectedPlateId,
                            insertAtTop = insertAtTop,
                            quantity = quantity,
                        ),
                    )
                },
            ) {
                Text(text = "Reprint")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancel")
            }
        },
    )
}

private fun buildMetrics(
    archive: ArchiveItem,
    printerLabel: String,
    currency: String?,
    is24Hour: Boolean,
): List<MetricEntry> = buildList {
    add(MetricEntry("Status", archiveStatusLabel(archive.status), Icons.Rounded.CheckCircleOutline))
    val duration = (archive.actualTimeSeconds ?: archive.printTimeSeconds)
        ?.takeIf { it > 0 }
        ?.let { DateTimeUtils.formatDurationSeconds(it.toLong()) }
        ?: "—"
    add(MetricEntry("Duration", duration, Icons.Rounded.Schedule))
    val filament = archive.filamentUsedGrams?.let(::archiveFormatGrams) ?: "—"
    add(MetricEntry("Filament", filament, Icons.Rounded.Palette))
    add(MetricEntry("Printer", printerLabel, Icons.Rounded.Print))

    val cost = archive.totalCost ?: archive.cost
    if (cost != null) {
        val formatted = String.format(Locale.US, "%.2f", cost)
        val display = if (currency.isNullOrBlank()) formatted else "$currency $formatted"
        add(MetricEntry("Cost", display, Icons.Rounded.Payments))
    }

    val layersText = listOfNotNull(
        archive.layerHeight?.let { "${formatEditableNumber(it)} mm" },
        archive.totalLayers?.let { "$it" },
    ).joinToString(" · ")
    if (layersText.isNotEmpty()) {
        add(MetricEntry("Layers", layersText, Icons.Rounded.Layers))
    }
    archive.nozzleDiameter?.let { nozzle ->
        add(MetricEntry("Nozzle", "${formatEditableNumber(nozzle)} mm", Icons.Rounded.Straighten))
    }
    archive.filamentType?.takeIf { it.isNotBlank() }?.let { material ->
        add(MetricEntry("Material", material, Icons.Rounded.Palette))
    }
    if (archive.runCount > 1) {
        add(MetricEntry("Runs", archive.runCount.toString(), Icons.Rounded.Replay))
    }
    archiveFormatTimestamp(archive.createdAt, is24Hour)?.let { created ->
        add(MetricEntry("Created", created, Icons.Rounded.Event))
    }
    archiveFormatTimestamp(archive.completedAt, is24Hour)?.let { completed ->
        add(MetricEntry("Completed", completed, Icons.Rounded.Event))
    }
}

private fun formatEditableNumber(value: Double): String {
    val raw = String.format(Locale.US, "%.2f", value)
    return raw.trimEnd('0').trimEnd('.')
}

private fun sameOptionalDouble(a: Double?, b: Double?): Boolean =
    if (a == null || b == null) a == b else abs(a - b) < 0.001

private fun tryStartExternalUrl(
    context: Context,
    uri: Uri,
    preferVideo: Boolean,
): Boolean {
    val extraFlags = if (context !is Activity) Intent.FLAG_ACTIVITY_NEW_TASK else 0
    if (preferVideo) {
        val videoIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/*")
            addFlags(extraFlags)
        }
        try {
            context.startActivity(videoIntent)
            return true
        } catch (_: ActivityNotFoundException) {
            // Fall through to generic browser/VIEW intent.
        } catch (_: SecurityException) {
            return false
        }
    }
    val viewIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(extraFlags)
    }
    return try {
        context.startActivity(viewIntent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
