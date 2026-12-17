package tech.printbuddy.mobile.phone.ui.files

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateUtils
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.Printer
import tech.printbuddy.mobile.phone.data.model.PrinterFileEntry
import tech.printbuddy.mobile.phone.data.model.PrinterFileListing
import tech.printbuddy.mobile.phone.data.model.PrinterStorage
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.repo.PrinterDownloadJob
import tech.printbuddy.mobile.phone.data.repo.PrinterDownloadJobState
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.ConfirmDialog
import tech.printbuddy.mobile.phone.ui.common.EmptyState
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import tech.printbuddy.mobile.phone.ui.common.SearchField
import tech.printbuddy.mobile.phone.ui.printers.hasPermission
import java.io.File
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

private const val DOWNLOAD_POLL_INTERVAL_MS = 1_000L
private const val DOWNLOAD_MAX_WAIT_MS = 10L * 60_000L
private const val PENDING_DOWNLOAD_DIR_NAME = "pending_printer_downloads"
private const val PENDING_DOWNLOAD_FILE_PREFIX = "pb_pending_dl_"
private const val PENDING_DOWNLOAD_FILE_SUFFIX = ".json"
private const val PENDING_DOWNLOAD_TTL_MS = 24L * 60L * 60_000L
private val PENDING_DOWNLOAD_ID_REGEX = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

private data class PendingPrinterUpload(
    val uri: Uri,
    val directory: String,
    val fileName: String,
    val contentType: String?,
    val fileSize: Long?,
)

private data class PendingPrinterDownload(
    val entries: List<PrinterFileEntry>,
    val suggestedName: String,
    val asZip: Boolean,
    val directory: String = "/",
    val createdAtElapsedMs: Long = SystemClock.elapsedRealtime(),
    val bootCount: Int = -1,
)

private fun currentBootCount(context: Context): Int = runCatching {
    Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
}.getOrDefault(-1)

private fun isPendingDownloadExpired(
    createdAtElapsedMs: Long,
    bootCount: Int,
    currentBootCount: Int,
    nowElapsedMs: Long = SystemClock.elapsedRealtime(),
): Boolean {
    if (createdAtElapsedMs <= 0L) return true
    if (bootCount != currentBootCount) return true
    if (nowElapsedMs < createdAtElapsedMs) return true
    return nowElapsedMs - createdAtElapsedMs > PENDING_DOWNLOAD_TTL_MS
}

private fun pendingDownloadDir(context: Context): File =
    File(context.applicationContext.noBackupFilesDir, PENDING_DOWNLOAD_DIR_NAME)

private fun pendingDownloadFile(dir: File, id: String): File? {
    if (!PENDING_DOWNLOAD_ID_REGEX.matches(id)) return null
    return File(dir, "$PENDING_DOWNLOAD_FILE_PREFIX$id$PENDING_DOWNLOAD_FILE_SUFFIX")
}

private fun savePendingDownloadManifest(
    dir: File,
    id: String,
    baseUrl: String,
    printerId: Int,
    request: PendingPrinterDownload,
): Boolean = runCatching {
    if (!dir.isDirectory && !dir.mkdirs()) return false
    val nowWallMs = System.currentTimeMillis()
    val cutoff = nowWallMs - PENDING_DOWNLOAD_TTL_MS
    dir.listFiles { file ->
        val modified = file.lastModified()
        file.isFile &&
            file.name.startsWith(PENDING_DOWNLOAD_FILE_PREFIX) &&
            (
                file.name.endsWith(PENDING_DOWNLOAD_FILE_SUFFIX) ||
                    file.name.endsWith("$PENDING_DOWNLOAD_FILE_SUFFIX.tmp")
                ) &&
            (modified < cutoff || modified > nowWallMs + PENDING_DOWNLOAD_TTL_MS)
    }?.forEach { runCatching { it.delete() } }
    val target = pendingDownloadFile(dir, id) ?: return false
    val json = JSONObject().apply {
        put("baseUrl", baseUrl)
        put("printerId", printerId)
        put("createdAtElapsedMs", request.createdAtElapsedMs)
        put("bootCount", request.bootCount)
        put("suggestedName", request.suggestedName)
        put("asZip", request.asZip)
        put("directory", request.directory)
        put(
            "entries",
            JSONArray().apply {
                request.entries.forEach { entry ->
                    put(
                        JSONObject().apply {
                            put("name", entry.name)
                            put("path", entry.path)
                            put("isDirectory", entry.isDirectory)
                            put("size", entry.size)
                        },
                    )
                }
            },
        )
    }.toString()
    val tmp = File(dir, "${target.name}.tmp")
    try {
        tmp.writeText(json, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(json, Charsets.UTF_8)
        }
    } finally {
        if (tmp.exists()) runCatching { tmp.delete() }
    }
    true
}.getOrDefault(false)

private fun readPendingDownloadManifest(
    dir: File,
    id: String,
    expectedBaseUrl: String,
    expectedPrinterId: Int,
    currentBootCount: Int,
    consume: Boolean,
): PendingPrinterDownload? {
    val file = pendingDownloadFile(dir, id) ?: return null
    var result: PendingPrinterDownload? = null
    try {
        if (!file.isFile) return null
        val obj = JSONObject(file.readText(Charsets.UTF_8))
        val createdAtElapsedMs = obj.optLong("createdAtElapsedMs", -1L)
        val bootCount = obj.optInt("bootCount", Int.MIN_VALUE)
        if (isPendingDownloadExpired(createdAtElapsedMs, bootCount, currentBootCount)) {
            return null
        }
        if (obj.optString("baseUrl", "") != expectedBaseUrl ||
            obj.optInt("printerId", Int.MIN_VALUE) != expectedPrinterId
        ) {
            return null
        }
        val suggestedName = obj.optString("suggestedName", "")
        if (suggestedName.isBlank()) return null
        val directory = obj.optString("directory", "/")
        val arr = obj.getJSONArray("entries")
        val entries = ArrayList<PrinterFileEntry>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            val name = item.optString("name", "")
            val path = item.optString("path", "")
            val isDirectory = item.optBoolean("isDirectory", false)
            val entry = PrinterFileEntry(
                name = name,
                path = path,
                isDirectory = isDirectory,
                size = item.optLong("size", 0L),
            )
            if (isDirectory ||
                (path.isBlank() && name.isBlank()) ||
                resolvedEntryPath(entry, directory).endsWith('/')
            ) {
                return null
            }
            entries.add(entry)
        }
        if (entries.isEmpty()) return null
        result = PendingPrinterDownload(
            entries = entries,
            suggestedName = suggestedName,
            asZip = obj.getBoolean("asZip"),
            directory = directory,
            createdAtElapsedMs = createdAtElapsedMs,
            bootCount = bootCount,
        )
        return result
    } catch (_: Exception) {
        return null
    } finally {
        if (consume || result == null) {
            runCatching { file.delete() }
        }
    }
}

private fun deletePendingDownloadManifest(dir: File, id: String) {
    pendingDownloadFile(dir, id)?.let { file ->
        runCatching { file.delete() }
    }
}

private data class ActivePrinterTransfer(
    val title: String,
    val statusText: String? = null,
    val fractionOverride: Float? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrinterFilesScreen(
    session: Session,
    printerId: Int,
    printerName: String,
    currentUser: CurrentUser?,
    onBack: () -> Unit,
    @Suppress("UNUSED_PARAMETER")
    onOpenQueue: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val authMode = session.profile.authMode

    var currentPath by remember(session, printerId) { mutableStateOf("/") }
    var listing by remember(session, printerId) { mutableStateOf<PrinterFileListing?>(null) }
    var storage by remember(session, printerId) { mutableStateOf(PrinterStorage()) }
    var printer by remember(session, printerId) { mutableStateOf<Printer?>(null) }
    var hasLoaded by remember(session, printerId) { mutableStateOf(false) }
    var loading by remember(session, printerId) { mutableStateOf(true) }
    var refreshing by remember(session, printerId) { mutableStateOf(false) }
    var error by remember(session, printerId) { mutableStateOf<String?>(null) }
    var refreshNonce by remember(session, printerId) { mutableIntStateOf(0) }
    var searchQuery by remember(session, printerId) { mutableStateOf("") }

    var selectionMode by remember(session, printerId) { mutableStateOf(false) }
    var selectedPaths by remember(session, printerId) { mutableStateOf<Set<String>>(emptySet()) }
    var overflowExpanded by remember { mutableStateOf(false) }

    var activeTransfer by remember(session, printerId) { mutableStateOf<ActivePrinterTransfer?>(null) }
    val transferProgressFlow = remember(session, printerId) { MutableStateFlow<Pair<Long, Long>?>(null) }
    val transferProgress by transferProgressFlow.collectAsState()
    var transferJob by remember(session, printerId) { mutableStateOf<Job?>(null) }
    val activeDownloadJobId = remember(session, printerId) { AtomicReference<String?>(null) }

    var pendingUploadConflict by remember { mutableStateOf<PendingPrinterUpload?>(null) }
    var pendingDownloadId by rememberSaveable(
        session.profile.baseUrl,
        printerId,
    ) { mutableStateOf<String?>(null) }
    var pendingDownloadCache by remember(
        session.profile.baseUrl,
        printerId,
    ) { mutableStateOf<PendingPrinterDownload?>(null) }
    var preparingDownload by remember(session, printerId) { mutableStateOf(false) }
    var startingEntry by remember { mutableStateOf<PrinterFileEntry?>(null) }
    var deletingEntries by remember { mutableStateOf<List<PrinterFileEntry>?>(null) }
    var mutating by remember(session, printerId) { mutableStateOf(false) }

    val traits = remember(printer) { printer?.traits() }
    val canAccessFiles = hasPermission(currentUser, authMode, Permissions.PRINTERS_FILES)
    val canControl = hasPermission(currentUser, authMode, Permissions.PRINTERS_CONTROL)
    val canBrowse = traits?.canBrowseFiles != false
    val canUpload = canAccessFiles && (traits?.canUploadFiles ?: true)
    val canDownload = canAccessFiles && (traits?.canDownloadFiles ?: true)
    // Fail closed until printer metadata loads: delete returns bare 500 on Moonraker.
    val canDelete = canAccessFiles && traits?.canDeleteFiles == true
    val canStart = canAccessFiles && canControl && (traits?.canStartFromStorage ?: true)
    val canMultiSelect = canDownload || canDelete

    fun showSnack(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short,
            )
        }
    }

    LaunchedEffect(session, printerId) {
        printer = try {
            session.printers.get(printerId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    LaunchedEffect(session, printerId, currentPath, refreshNonce, canBrowse) {
        if (!canBrowse) {
            loading = false
            refreshing = false
            hasLoaded = true
            return@LaunchedEffect
        }
        val targetPath = currentPath
        if (hasLoaded) {
            refreshing = true
        } else {
            loading = true
        }
        error = null
        try {
            val (fetchedListing, fetchedStorage) = coroutineScope {
                val filesDeferred = async { session.files.listPrinterFiles(printerId, targetPath) }
                val storageDeferred = async {
                    try {
                        session.files.getPrinterStorage(printerId)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ApiException) {
                        // GET /printers/{id}/storage requires printers:read while /files requires
                        // printers:files; treat endpoint-scoped 403 as absent storage metadata.
                        if (e.isForbidden && !e.isApiKeyOwnerDisabled && !e.isEdgeAccessError) {
                            PrinterStorage()
                        } else {
                            throw e
                        }
                    }
                }
                filesDeferred.await() to storageDeferred.await()
            }
            listing = fetchedListing
            storage = fetchedStorage
            hasLoaded = true
            val validPaths = fetchedListing.files
                .filter { !it.isDirectory }
                .map { resolvedEntryPath(it, targetPath) }
                .toSet()
            selectedPaths = selectedPaths.intersect(validPaths)
            if (selectedPaths.isEmpty()) selectionMode = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = formatFilesError(e, "Could not load printer storage.")
            if (hasLoaded) showSnack(msg) else error = msg
        } finally {
            loading = false
            refreshing = false
        }
    }

    DisposableEffect(session, printerId) {
        onDispose { transferJob?.cancel() }
    }

    fun navigateTo(path: String) {
        val normalized = normalizePrinterPath(path)
        if (normalized != currentPath) {
            searchQuery = ""
            selectionMode = false
            selectedPaths = emptySet()
            currentPath = normalized
        }
    }

    val isAtRoot = currentPath == "/"
    BackHandler(enabled = selectionMode || !isAtRoot) {
        if (selectionMode) {
            selectionMode = false
            selectedPaths = emptySet()
        } else {
            navigateTo(parentPrinterPath(currentPath))
        }
    }

    suspend fun executeUpload(pending: PendingPrinterUpload, conflictStrategy: String?) {
        activeTransfer = ActivePrinterTransfer(title = "Uploading ${pending.fileName}")
        transferProgressFlow.value = 0L to (pending.fileSize ?: -1L)
        val uploaded = withContext(Dispatchers.IO) {
            session.files.uploadPrinterFile(
                printerId = printerId,
                directory = pending.directory,
                contentResolver = context.contentResolver,
                uri = pending.uri,
                fileName = pending.fileName,
                conflictStrategy = conflictStrategy,
                contentType = pending.contentType,
                contentLength = pending.fileSize,
                onProgress = { written, total ->
                    transferProgressFlow.value = written to total
                },
            )
        }
        if (normalizePrinterPath(currentPath) == normalizePrinterPath(pending.directory)) {
            refreshNonce++
        }
        val savedName = uploaded.path.substringAfterLast('/').ifBlank { pending.fileName }
        showSnack(if (uploaded.renamed) "Uploaded as $savedName." else "Uploaded $savedName.")
    }

    fun launchUpload(pending: PendingPrinterUpload, conflictStrategy: String? = null) {
        if (activeTransfer != null || preparingDownload) {
            showSnack("Another transfer is already in progress.")
            return
        }
        val uploadBanner = ActivePrinterTransfer(title = "Uploading ${pending.fileName}")
        activeTransfer = uploadBanner
        transferJob = scope.launch {
            try {
                executeUpload(pending, conflictStrategy)
            } catch (e: CancellationException) {
                showSnack("Upload cancelled.")
                throw e
            } catch (e: ApiException) {
                if (conflictStrategy == null &&
                    (e.statusCode == 409 || e.code == ApiErrorCode.CONFLICT)
                ) {
                    pendingUploadConflict = pending
                } else {
                    showSnack(formatFilesError(e, "Could not upload ${pending.fileName}."))
                }
            } catch (e: Exception) {
                showSnack(formatFilesError(e, "Could not upload ${pending.fileName}."))
            } finally {
                activeTransfer = null
                transferProgressFlow.value = null
                transferJob = null
            }
        }
    }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null || activeTransfer != null || preparingDownload) return@rememberLauncherForActivityResult
        val targetDir = currentPath
        transferJob?.cancel()
        activeTransfer = ActivePrinterTransfer(title = "Preparing upload…")
        transferProgressFlow.value = 0L to -1L
        transferJob = scope.launch {
            var resolvedPending: PendingPrinterUpload? = null
            try {
                val (name, size, mime) = withContext(Dispatchers.IO) {
                    val (resolvedName, resolvedSize) = resolveDocumentMeta(context, uri)
                    Triple(resolvedName, resolvedSize, context.contentResolver.getType(uri))
                }
                val pending = PendingPrinterUpload(
                    uri = uri,
                    directory = targetDir,
                    fileName = name,
                    contentType = mime,
                    fileSize = size,
                )
                resolvedPending = pending
                executeUpload(pending, conflictStrategy = null)
            } catch (e: CancellationException) {
                showSnack("Upload cancelled.")
                throw e
            } catch (e: ApiException) {
                val pending = resolvedPending
                if (pending != null && (e.statusCode == 409 || e.code == ApiErrorCode.CONFLICT)) {
                    pendingUploadConflict = pending
                } else {
                    showSnack(
                        formatFilesError(
                            e,
                            "Could not upload ${pending?.fileName ?: "file"}.",
                        ),
                    )
                }
            } catch (e: Exception) {
                showSnack(
                    formatFilesError(
                        e,
                        "Could not upload ${resolvedPending?.fileName ?: "file"}.",
                    ),
                )
            } finally {
                activeTransfer = null
                transferProgressFlow.value = null
                transferJob = null
            }
        }
    }

    fun startDownloadToUri(uri: Uri, request: PendingPrinterDownload) {
        val targetDir = request.directory
        transferJob?.cancel()
        activeDownloadJobId.set(null)
        activeTransfer = ActivePrinterTransfer(
            title = if (request.asZip) {
                "Downloading ${request.entries.size} files"
            } else {
                "Downloading ${request.suggestedName}"
            },
            statusText = if (request.asZip) "Preparing download…" else null,
        )
        transferProgressFlow.value = 0L to (
            if (!request.asZip) request.entries.firstOrNull()?.size?.takeIf { it > 0L } ?: -1L else -1L
            )
        transferJob = scope.launch {
            var completed = false
            val outputOpened = AtomicBoolean(false)
            try {
                val finishedJob: PrinterDownloadJob? = if (request.entries.size == 1 && !request.asZip) {
                    val entry = request.entries.first()
                    val entryPath = resolvedEntryPath(entry, targetDir)
                    val directError = try {
                        withContext(Dispatchers.IO) {
                            val transferContext = coroutineContext
                            DeferredOutputStream {
                                transferContext.ensureActive()
                                outputOpened.set(true)
                                openTruncatedOutputStream(context.contentResolver, uri)
                            }.use { out ->
                                session.files.downloadPrinterFileTo(
                                    printerId = printerId,
                                    path = entryPath,
                                    output = out,
                                    onProgress = { read, total ->
                                        val effectiveTotal = if (total > 0L) total else entry.size.takeIf { it > 0L } ?: -1L
                                        transferProgressFlow.value = read to effectiveTotal
                                    },
                                )
                                // Truncate/create cleanly for a legitimate 0-byte 2xx response.
                                transferContext.ensureActive()
                                out.ensureOpened()
                            }
                        }
                        null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: ApiException) {
                        val shouldFallback = e.statusCode == 409 ||
                            e.code == ApiErrorCode.CONFLICT ||
                            e.isRouteAbsent ||
                            e.statusCode == 501 ||
                            e.statusCode == 504
                        if (shouldFallback) e else throw e
                    }
                    if (directError != null) {
                        transferProgressFlow.value = 0L to -1L
                        activeTransfer = activeTransfer?.copy(
                            statusText = "Preparing download…",
                            fractionOverride = null,
                        )
                        runAsyncPrinterDownloadJob(
                            session = session,
                            printerId = printerId,
                            directory = targetDir,
                            entries = request.entries,
                            suggestedFilename = request.suggestedName,
                            asZip = false,
                            uri = uri,
                            contentResolver = context.contentResolver,
                            activeDownloadJobId = activeDownloadJobId,
                            onOutputOpened = { outputOpened.set(true) },
                            onStatus = { status, fraction ->
                                activeTransfer = activeTransfer?.copy(
                                    statusText = status,
                                    fractionOverride = fraction,
                                )
                            },
                            onProgress = { read, total ->
                                activeTransfer = activeTransfer?.copy(
                                    statusText = null,
                                    fractionOverride = null,
                                )
                                transferProgressFlow.value = read to total
                            },
                        ) ?: throw directError
                    } else {
                        null
                    }
                } else {
                    runAsyncPrinterDownloadJob(
                        session = session,
                        printerId = printerId,
                        directory = targetDir,
                        entries = request.entries,
                        suggestedFilename = request.suggestedName,
                        asZip = true,
                        uri = uri,
                        contentResolver = context.contentResolver,
                        activeDownloadJobId = activeDownloadJobId,
                        onOutputOpened = { outputOpened.set(true) },
                        onStatus = { status, fraction ->
                            activeTransfer = activeTransfer?.copy(
                                statusText = status,
                                fractionOverride = fraction,
                            )
                        },
                        onProgress = { read, total ->
                            activeTransfer = activeTransfer?.copy(
                                statusText = null,
                                fractionOverride = null,
                            )
                            transferProgressFlow.value = read to total
                        },
                    ) ?: throw IllegalStateException(
                        "This server does not support multi-file download jobs.",
                    )
                }
                completed = true
                if (finishedJob != null && finishedJob.failed > 0) {
                    showSnack(
                        "Saved ${finishedJob.successful} of ${finishedJob.requested} files " +
                            "(${finishedJob.failed} failed).",
                    )
                } else {
                    showSnack("Saved ${request.suggestedName}.")
                }
                if (selectionMode) {
                    selectionMode = false
                    selectedPaths = emptySet()
                }
            } catch (e: CancellationException) {
                val jobId = activeDownloadJobId.getAndSet(null)
                if (jobId != null) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        runCatching { session.files.cancelPrinterDownloadJob(printerId, jobId) }
                    }
                }
                // Do not call DocumentsContract.deleteDocument: SAF CreateDocument can return an
                // existing document chosen for replacement without distinguishing it from a new one.
                val fileNote = when {
                    completed -> ""
                    outputOpened.get() -> " The destination file may contain incomplete data and was not deleted."
                    else -> " The selected file was left unchanged."
                }
                showSnack("Download cancelled.$fileNote")
                throw e
            } catch (e: Exception) {
                val jobId = activeDownloadJobId.getAndSet(null)
                if (jobId != null) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        runCatching { session.files.cancelPrinterDownloadJob(printerId, jobId) }
                    }
                }
                val fallback = if (e is IllegalStateException && !e.message.isNullOrBlank()) {
                    e.message ?: "Could not download file."
                } else {
                    "Could not download ${request.suggestedName}."
                }
                val fileNote = when {
                    completed -> ""
                    outputOpened.get() -> " The destination file may contain incomplete data and was not deleted."
                    else -> " The selected file was left unchanged."
                }
                showSnack("${formatFilesError(e, fallback)}$fileNote")
            } finally {
                activeTransfer = null
                transferProgressFlow.value = null
                transferJob = null
            }
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
    ) { uri: Uri? ->
        val requestId = pendingDownloadId
        val cached = pendingDownloadCache
        pendingDownloadId = null
        pendingDownloadCache = null
        val manifestDir = pendingDownloadDir(context)
        val bootCount = currentBootCount(context)
        if (uri == null) {
            if (requestId != null) {
                scope.launch(NonCancellable + Dispatchers.IO) {
                    deletePendingDownloadManifest(manifestDir, requestId)
                }
            }
            return@rememberLauncherForActivityResult
        }
        // Leave the returned URI untouched whenever a download does not start: SAF CreateDocument
        // can return an existing document chosen for replacement without reporting ownership.
        if (activeTransfer != null || preparingDownload) {
            if (requestId != null) {
                scope.launch(NonCancellable + Dispatchers.IO) {
                    deletePendingDownloadManifest(manifestDir, requestId)
                }
            }
            showSnack("Another transfer is already in progress. The selected file was left unchanged.")
            return@rememberLauncherForActivityResult
        }
        if (cached != null) {
            if (requestId != null) {
                scope.launch(NonCancellable + Dispatchers.IO) {
                    deletePendingDownloadManifest(manifestDir, requestId)
                }
            }
            if (isPendingDownloadExpired(cached.createdAtElapsedMs, cached.bootCount, bootCount)) {
                showSnack("Download request expired. The selected file was left unchanged.")
                return@rememberLauncherForActivityResult
            }
            startDownloadToUri(uri, cached)
            return@rememberLauncherForActivityResult
        }
        if (requestId == null) {
            showSnack("Download request was lost. The selected file was left unchanged.")
            return@rememberLauncherForActivityResult
        }
        val reservation = ActivePrinterTransfer(title = "Restoring download…")
        activeTransfer = reservation
        preparingDownload = true
        var restoreFinished = false
        val restoreJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var transferStarted = false
            try {
                val restored = withContext(Dispatchers.IO) {
                    readPendingDownloadManifest(
                        dir = manifestDir,
                        id = requestId,
                        expectedBaseUrl = session.profile.baseUrl,
                        expectedPrinterId = printerId,
                        currentBootCount = bootCount,
                        consume = true,
                    )
                }
                val restoredExpired = restored != null &&
                    isPendingDownloadExpired(restored.createdAtElapsedMs, restored.bootCount, bootCount)
                if (restored == null || restoredExpired || activeTransfer !== reservation) {
                    val message = when {
                        restoredExpired -> "Download request expired. The selected file was left unchanged."
                        restored == null -> "Download request was lost. The selected file was left unchanged."
                        else -> "Another transfer is already in progress. The selected file was left unchanged."
                    }
                    showSnack(message)
                } else {
                    transferStarted = true
                    restoreFinished = true
                    preparingDownload = false
                    transferJob = null
                    startDownloadToUri(uri, restored)
                }
            } catch (e: CancellationException) {
                if (!transferStarted) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        deletePendingDownloadManifest(manifestDir, requestId)
                    }
                }
                throw e
            } finally {
                restoreFinished = true
                if (!transferStarted) {
                    preparingDownload = false
                    if (activeTransfer === reservation) {
                        activeTransfer = null
                        transferJob = null
                    }
                }
            }
        }
        if (!restoreFinished && activeTransfer === reservation) {
            transferJob = restoreJob
        }
    }

    fun requestDownload(entries: List<PrinterFileEntry>) {
        val manifestDir = pendingDownloadDir(context)
        val bootCount = currentBootCount(context)
        val staleCache = pendingDownloadCache
        if (staleCache != null &&
            isPendingDownloadExpired(staleCache.createdAtElapsedMs, staleCache.bootCount, bootCount)
        ) {
            pendingDownloadCache = null
            val expiredId = pendingDownloadId
            pendingDownloadId = null
            if (expiredId != null) {
                scope.launch(NonCancellable + Dispatchers.IO) {
                    deletePendingDownloadManifest(manifestDir, expiredId)
                }
            }
        }
        if (entries.isEmpty() ||
            activeTransfer != null ||
            preparingDownload ||
            pendingDownloadCache != null
        ) {
            return
        }
        val existingId = pendingDownloadId
        val asZip = entries.size > 1
        val suggested = if (asZip) {
            val base = printerName.trim()
                .replace(Regex("[^A-Za-z0-9._-]+"), "_")
                .trim('_')
                .ifEmpty { "printer" }
            "$base-files.zip"
        } else {
            entries.first().name.ifBlank { "download.gcode" }
        }
        val request = PendingPrinterDownload(
            entries = entries,
            suggestedName = suggested,
            asZip = asZip,
            directory = currentPath,
            createdAtElapsedMs = SystemClock.elapsedRealtime(),
            bootCount = bootCount,
        )
        val newId = UUID.randomUUID().toString().lowercase(Locale.US)
        val reservation = ActivePrinterTransfer(title = "Preparing download…")
        activeTransfer = reservation
        preparingDownload = true
        transferJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            var launched = false
            try {
                if (existingId != null) {
                    val stillPending = withContext(Dispatchers.IO) {
                        readPendingDownloadManifest(
                            dir = manifestDir,
                            id = existingId,
                            expectedBaseUrl = session.profile.baseUrl,
                            expectedPrinterId = printerId,
                            currentBootCount = bootCount,
                            consume = false,
                        ) != null
                    }
                    if (stillPending && pendingDownloadId == existingId) {
                        return@launch
                    }
                    if (pendingDownloadId == existingId) {
                        pendingDownloadId = null
                    }
                }
                val saved = withContext(Dispatchers.IO) {
                    savePendingDownloadManifest(
                        dir = manifestDir,
                        id = newId,
                        baseUrl = session.profile.baseUrl,
                        printerId = printerId,
                        request = request,
                    )
                }
                if (!saved) {
                    showSnack("Could not prepare download. Please try again.")
                    return@launch
                }
                if (activeTransfer !== reservation) {
                    withContext(NonCancellable + Dispatchers.IO) {
                        deletePendingDownloadManifest(manifestDir, newId)
                    }
                    return@launch
                }
                preparingDownload = false
                activeTransfer = null
                transferJob = null
                pendingDownloadId = newId
                pendingDownloadCache = request
                try {
                    createDocumentLauncher.launch(suggested)
                    launched = true
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    if (pendingDownloadId == newId) {
                        pendingDownloadId = null
                        pendingDownloadCache = null
                    }
                    withContext(NonCancellable + Dispatchers.IO) {
                        deletePendingDownloadManifest(manifestDir, newId)
                    }
                    showSnack("Could not open the file picker. Please try again.")
                }
            } catch (e: CancellationException) {
                if (!launched) {
                    if (pendingDownloadId == newId) {
                        pendingDownloadId = null
                        pendingDownloadCache = null
                    }
                    withContext(NonCancellable + Dispatchers.IO) {
                        deletePendingDownloadManifest(manifestDir, newId)
                    }
                }
                throw e
            } finally {
                if (!launched) {
                    preparingDownload = false
                    if (activeTransfer === reservation) {
                        activeTransfer = null
                        transferJob = null
                    }
                }
            }
        }
    }

    val currentListing = listing
    val visibleEntries = remember(currentListing) {
        currentListing?.files.orEmpty()
            .filter { it.name != "." && it.name.isNotBlank() }
    }
    val allFiles = remember(visibleEntries) { visibleEntries.filter { !it.isDirectory } }
    val filteredEntries = remember(visibleEntries, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        val filtered = if (q.isEmpty()) {
            visibleEntries
        } else {
            visibleEntries.filter { it.name.lowercase(Locale.US).contains(q) }
        }
        filtered.sortedWith(
            compareByDescending<PrinterFileEntry> { it.isDirectory }
                .thenBy { it.name.lowercase(Locale.US) },
        )
    }
    val selectedEntries = remember(allFiles, selectedPaths, currentPath) {
        allFiles.filter { resolvedEntryPath(it, currentPath) in selectedPaths }
    }
    val segments = remember(currentPath) { parsePrinterPathSegments(currentPath) }
    val supportedExtensions = currentListing?.supportedPrintExtensions.orEmpty()

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = printerName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Printer storage",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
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
                    IconButton(onClick = { refreshNonce++ }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh",
                        )
                    }
                    if (canBrowse && canMultiSelect && allFiles.isNotEmpty()) {
                        Box {
                            IconButton(onClick = { overflowExpanded = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "More options",
                                )
                            }
                            DropdownMenu(
                                expanded = overflowExpanded,
                                onDismissRequest = { overflowExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = {
                                        Text(if (selectionMode) "Exit selection" else "Select files")
                                    },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Checklist, contentDescription = null)
                                    },
                                    onClick = {
                                        overflowExpanded = false
                                        if (selectionMode) {
                                            selectionMode = false
                                            selectedPaths = emptySet()
                                        } else {
                                            selectionMode = true
                                        }
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (canBrowse && canUpload && !selectionMode) {
                ExtendedFloatingActionButton(
                    onClick = {
                        if (activeTransfer == null && !preparingDownload && !mutating) {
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
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (!canBrowse) {
                EmptyState(
                    icon = Icons.Rounded.SdStorage,
                    title = "Storage browsing unavailable",
                    subtitle = "This printer provider does not expose on-device storage browsing.",
                )
            } else {
                if (storage.hasData) {
                    PrinterStorageBar(
                        storage = storage,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }

                if (currentListing?.printerUnavailable == true) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Printer is currently unavailable. Pull to refresh once it is online.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }

                PrinterBreadcrumbBar(
                    segments = segments,
                    onSelectPath = ::navigateTo,
                )

                SearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = if (isAtRoot) "Search printer storage…" else "Search in ${segments.last().first}…",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )

                if (selectionMode) {
                    PrinterSelectionBar(
                        selectedCount = selectedEntries.size,
                        allSelected = allFiles.isNotEmpty() && selectedEntries.size == allFiles.size,
                        canDownload = canDownload && activeTransfer == null && !mutating,
                        canDelete = canDelete && activeTransfer == null && !mutating,
                        onToggleSelectAll = {
                            selectedPaths = if (selectedEntries.size == allFiles.size) {
                                emptySet()
                            } else {
                                allFiles.map { resolvedEntryPath(it, currentPath) }.toSet()
                            }
                        },
                        onDownload = { requestDownload(selectedEntries) },
                        onDelete = { deletingEntries = selectedEntries },
                        onClear = {
                            selectionMode = false
                            selectedPaths = emptySet()
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                val transfer = activeTransfer
                if (transfer != null) {
                    UploadProgressBanner(
                        fileName = transfer.title,
                        progress = transferProgress,
                        onCancel = { transferJob?.cancel() },
                        titleOverride = transfer.title,
                        subtitleOverride = transfer.statusText,
                        fractionOverride = transfer.fractionOverride,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                when {
                    loading && !hasLoaded -> LoadingState(message = "Loading printer storage…")
                    error != null && !hasLoaded -> ErrorState(
                        message = error ?: "Could not load printer storage.",
                        onRetry = { refreshNonce++ },
                    )
                    else -> {
                        PullToRefreshBox(
                            isRefreshing = refreshing,
                            onRefresh = { refreshNonce++ },
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            when {
                                visibleEntries.isEmpty() -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState()),
                                    ) {
                                        EmptyState(
                                            icon = Icons.Rounded.FolderOpen,
                                            title = if (currentListing?.printerUnavailable == true) {
                                                "Printer unavailable"
                                            } else {
                                                "Directory is empty"
                                            },
                                            subtitle = if (currentListing?.printerUnavailable == true) {
                                                "Reconnect the printer to browse its on-device files."
                                            } else {
                                                "No files found in $currentPath."
                                            },
                                            actionLabel = if (!isAtRoot) "Go up" else null,
                                            onAction = if (!isAtRoot) {
                                                { navigateTo(parentPrinterPath(currentPath)) }
                                            } else {
                                                null
                                            },
                                            modifier = Modifier.padding(top = 48.dp, bottom = 120.dp),
                                        )
                                    }
                                }
                                filteredEntries.isEmpty() -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState()),
                                    ) {
                                        EmptyState(
                                            icon = Icons.Rounded.SearchOff,
                                            title = "No matching files",
                                            subtitle = "Try a different search in this directory.",
                                            actionLabel = "Clear search",
                                            onAction = { searchQuery = "" },
                                            modifier = Modifier.padding(top = 48.dp, bottom = 120.dp),
                                        )
                                    }
                                }
                                else -> {
                                    val nowMs = remember(currentListing, filteredEntries) {
                                        System.currentTimeMillis()
                                    }
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = 6.dp,
                                            bottom = 104.dp,
                                        ),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        items(
                                            items = filteredEntries,
                                            key = { entry ->
                                                "${if (entry.isDirectory) "d" else "f"}_${resolvedEntryPath(entry, currentPath)}_${entry.name}"
                                            },
                                        ) { entry ->
                                            val entryPath = resolvedEntryPath(entry, currentPath)
                                            val isSelected = !entry.isDirectory && entryPath in selectedPaths
                                            PrinterFileRow(
                                                entry = entry,
                                                nowMs = nowMs,
                                                selectionMode = selectionMode,
                                                selected = isSelected,
                                                canStart = canStart && isEntryPrintable(entry, supportedExtensions) && !mutating,
                                                canDownload = canDownload && activeTransfer == null && !mutating,
                                                canDelete = canDelete && activeTransfer == null && !mutating,
                                                canLongPressSelect = canMultiSelect && !entry.isDirectory,
                                                onOpenDirectory = {
                                                    if (entry.name == "..") {
                                                        navigateTo(parentPrinterPath(currentPath))
                                                    } else {
                                                        navigateTo(entryPath)
                                                    }
                                                },
                                                onToggleSelect = {
                                                    if (!selectionMode) selectionMode = true
                                                    selectedPaths = if (entryPath in selectedPaths) {
                                                        selectedPaths - entryPath
                                                    } else {
                                                        selectedPaths + entryPath
                                                    }
                                                    if (selectedPaths.isEmpty()) selectionMode = false
                                                },
                                                onLongPress = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    selectionMode = true
                                                    selectedPaths = selectedPaths + entryPath
                                                },
                                                onStartPrint = { startingEntry = entry },
                                                onDownload = { requestDownload(listOf(entry)) },
                                                onDelete = { deletingEntries = listOf(entry) },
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

    val conflict = pendingUploadConflict
    if (conflict != null) {
        AlertDialog(
            onDismissRequest = { pendingUploadConflict = null },
            title = { Text("File already exists") },
            text = {
                Text("\"${conflict.fileName}\" already exists in ${conflict.directory}. How would you like to proceed?")
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (canDelete) {
                        OutlinedButton(
                            onClick = {
                                pendingUploadConflict = null
                                launchUpload(conflict, conflictStrategy = "delete_replace")
                            },
                        ) {
                            Text("Replace")
                        }
                    }
                    Button(
                        onClick = {
                            pendingUploadConflict = null
                            launchUpload(conflict, conflictStrategy = "rename")
                        },
                    ) {
                        Text("Keep both")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingUploadConflict = null }) {
                    Text("Cancel")
                }
            },
        )
    }

    val entryToStart = startingEntry
    if (entryToStart != null) {
        ConfirmDialog(
            title = "Start print?",
            body = "Start printing \"${entryToStart.name}\" directly on $printerName?",
            confirmLabel = "Start print",
            onDismiss = { startingEntry = null },
            onConfirm = {
                startingEntry = null
                val entryPath = resolvedEntryPath(entryToStart, currentPath)
                scope.launch {
                    mutating = true
                    try {
                        session.files.startPrinterFile(printerId, entryPath)
                        showSnack("Started printing ${entryToStart.name}.")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        showSnack(formatFilesError(e, "Could not start print."))
                    } finally {
                        mutating = false
                    }
                }
            },
        )
    }

    val entriesToDelete = deletingEntries
    if (entriesToDelete != null && entriesToDelete.isNotEmpty()) {
        val count = entriesToDelete.size
        ConfirmDialog(
            title = if (count == 1) "Delete file?" else "Delete $count files?",
            body = if (count == 1) {
                "Permanently delete \"${entriesToDelete.first().name}\" from $printerName?"
            } else {
                "Permanently delete $count selected files from $printerName?"
            },
            confirmLabel = "Delete",
            destructive = true,
            onDismiss = { deletingEntries = null },
            onConfirm = {
                deletingEntries = null
                val targetDir = currentPath
                scope.launch {
                    mutating = true
                    var deleted = 0
                    var lastError: Throwable? = null
                    try {
                        for (entry in entriesToDelete) {
                            try {
                                session.files.deletePrinterFile(
                                    printerId = printerId,
                                    path = resolvedEntryPath(entry, targetDir),
                                )
                                deleted++
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                lastError = e
                            }
                        }
                        if (deleted > 0) {
                            selectionMode = false
                            selectedPaths = emptySet()
                            refreshNonce++
                        }
                        val err = lastError
                        when {
                            err == null -> showSnack(
                                if (deleted == 1) "File deleted." else "Deleted $deleted files.",
                            )
                            deleted > 0 -> showSnack(
                                "Deleted $deleted of $count files: ${formatFilesError(err, "some failed.")}",
                            )
                            else -> showSnack(formatFilesError(err, "Could not delete file."))
                        }
                    } finally {
                        mutating = false
                    }
                }
            },
        )
    }
}

private suspend fun runAsyncPrinterDownloadJob(
    session: Session,
    printerId: Int,
    directory: String,
    entries: List<PrinterFileEntry>,
    suggestedFilename: String,
    asZip: Boolean,
    uri: Uri,
    contentResolver: ContentResolver,
    activeDownloadJobId: AtomicReference<String?>,
    onStatus: (String, Float?) -> Unit,
    onProgress: (Long, Long) -> Unit,
    onOutputOpened: () -> Unit = {},
): PrinterDownloadJob? {
    val paths = entries.map { resolvedEntryPath(it, directory) }
    val sizes = if (entries.all { it.size > 0L }) {
        entries.associate { resolvedEntryPath(it, directory) to it.size }
    } else {
        null
    }
    var job = session.files.startPrinterDownloadJob(
        printerId = printerId,
        paths = paths,
        filename = suggestedFilename,
        sizes = sizes,
        asZip = asZip,
    ) ?: return null
    if (job.jobId.isNotBlank()) {
        activeDownloadJobId.set(job.jobId)
    } else if (!job.state.isTerminal) {
        throw IllegalStateException("Server returned a download job without an ID.")
    }

    val deadlineMs = SystemClock.elapsedRealtime() + DOWNLOAD_MAX_WAIT_MS
    while (!job.state.isTerminal) {
        when (job.state) {
            PrinterDownloadJobState.QUEUED -> onStatus("Queued on server…", null)
            else -> {
                if (job.requested > 0) {
                    val done = (job.successful + job.failed).coerceAtMost(job.requested)
                    val fraction = (done.toFloat() / job.requested.toFloat()).coerceIn(0f, 1f)
                    onStatus("Preparing $done of ${job.requested}…", fraction)
                } else {
                    onStatus("Preparing download…", null)
                }
            }
        }
        if (SystemClock.elapsedRealtime() > deadlineMs) {
            throw IllegalStateException("Timed out waiting for printer download preparation.")
        }
        delay(DOWNLOAD_POLL_INTERVAL_MS)
        job = session.files.getPrinterDownloadJob(printerId, job.jobId)
            ?: throw IllegalStateException("Download job expired before finishing.")
    }

    when (job.state) {
        PrinterDownloadJobState.READY -> Unit
        PrinterDownloadJobState.CANCELLED -> {
            activeDownloadJobId.set(null)
            throw CancellationException("Download cancelled.")
        }
        PrinterDownloadJobState.FAILED,
        PrinterDownloadJobState.UNKNOWN,
        PrinterDownloadJobState.QUEUED,
        PrinterDownloadJobState.PREPARING,
        -> {
            activeDownloadJobId.set(null)
            throw IllegalStateException(job.message ?: "Printer failed to prepare download.")
        }
    }

    val token = job.token
        ?: throw IllegalStateException("Download finished without a transfer token.")
    val downloadFilename = job.filename ?: suggestedFilename
    onStatus("Downloading $downloadFilename…", null)
    withContext(Dispatchers.IO) {
        val transferContext = coroutineContext
        DeferredOutputStream {
            transferContext.ensureActive()
            onOutputOpened()
            openTruncatedOutputStream(contentResolver, uri)
        }.use { out ->
            session.files.downloadPreparedPrinterFileTo(
                printerId = printerId,
                token = token,
                filename = downloadFilename,
                output = out,
                onProgress = onProgress,
            )
            // Truncate/create cleanly for a legitimate 0-byte 2xx response.
            transferContext.ensureActive()
            out.ensureOpened()
        }
    }
    activeDownloadJobId.set(null)
    return job
}

/**
 * Defers opening and truncating the SAF destination until the first response byte arrives
 * (or [ensureOpened] is called after a successful 0-byte response), so failed requests leave
 * an existing file chosen for replacement untouched.
 */
private class DeferredOutputStream(
    private val open: () -> OutputStream,
) : OutputStream() {
    private var delegate: OutputStream? = null

    fun ensureOpened(): OutputStream = delegate ?: open().also { delegate = it }

    override fun write(b: Int) {
        ensureOpened().write(b)
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        if (len > 0) ensureOpened().write(b, off, len)
    }

    override fun flush() {
        delegate?.flush()
    }

    override fun close() {
        delegate?.close()
    }
}

private fun openTruncatedOutputStream(resolver: ContentResolver, uri: Uri): OutputStream {
    val stream = try {
        resolver.openOutputStream(uri, "wt")
    } catch (_: IllegalArgumentException) {
        resolver.openOutputStream(uri)
    } catch (_: UnsupportedOperationException) {
        resolver.openOutputStream(uri)
    }
    return stream ?: throw IllegalStateException("Could not open destination file for writing.")
}

@Composable
private fun PrinterStorageBar(
    storage: PrinterStorage,
    modifier: Modifier = Modifier,
) {
    val used = storage.usedBytes?.takeIf { it >= 0L }
    val free = storage.freeBytes?.takeIf { it >= 0L }
    val total = if (used != null && free != null) used + free else null
    val fraction = if (used != null && total != null && total > 0L) {
        (used.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    } else {
        null
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SdStorage,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Storage",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                val summary = when {
                    used != null && total != null -> "${formatFileSize(used)} / ${formatFileSize(total)}"
                    used != null -> "${formatFileSize(used)} used"
                    free != null -> "${formatFileSize(free)} free"
                    else -> ""
                }
                if (summary.isNotEmpty()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (fraction != null) {
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = if (fraction >= 0.9f) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
                if (free != null) {
                    Text(
                        text = "${formatFileSize(free)} free · ${(fraction * 100f).roundToInt()}% used",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun PrinterBreadcrumbBar(
    segments: List<Pair<String, String>>,
    onSelectPath: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        val atRoot = segments.isEmpty()
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (atRoot) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                Color.Transparent
            },
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = !atRoot) { onSelectPath("/") },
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
        segments.forEachIndexed { index, (label, path) ->
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            val isLast = index == segments.lastIndex
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (isLast) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    Color.Transparent
                },
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isLast) { onSelectPath(path) },
            ) {
                Text(
                    text = label,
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
private fun PrinterSelectionBar(
    selectedCount: Int,
    allSelected: Boolean,
    canDownload: Boolean,
    canDelete: Boolean,
    onToggleSelectAll: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
                if (canDownload) {
                    AssistChip(
                        onClick = onDownload,
                        enabled = selectedCount > 0,
                        label = { Text(if (selectedCount > 1) "Download ZIP" else "Download") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                modifier = Modifier.size(AssistChipDefaults.IconSize),
                            )
                        },
                    )
                }
                if (canDelete) {
                    AssistChip(
                        onClick = onDelete,
                        enabled = selectedCount > 0,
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
}

@Composable
private fun PrinterFileRow(
    entry: PrinterFileEntry,
    nowMs: Long,
    selectionMode: Boolean,
    selected: Boolean,
    canStart: Boolean,
    canDownload: Boolean,
    canDelete: Boolean,
    canLongPressSelect: Boolean,
    onOpenDirectory: () -> Unit,
    onToggleSelect: () -> Unit,
    onLongPress: () -> Unit,
    onStartPrint: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val hasActions = !entry.isDirectory && (canStart || canDownload || canDelete)
    val isModel = !entry.isDirectory && isModelFilename(entry.name)

    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    val clickModifier = if (entry.isDirectory) {
        Modifier.clickable(onClick = onOpenDirectory)
    } else {
        Modifier.combinedClickable(
            hapticFeedbackEnabled = false,
            enabled = selectionMode || canLongPressSelect || hasActions,
            onClick = {
                if (selectionMode) {
                    onToggleSelect()
                } else if (hasActions) {
                    menuExpanded = true
                }
            },
            onLongClick = if (canLongPressSelect) onLongPress else null,
        )
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(clickModifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectionMode && !entry.isDirectory) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelect() },
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (entry.isDirectory) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = when {
                        entry.isDirectory -> Icons.Rounded.Folder
                        isModel -> Icons.Rounded.ViewInAr
                        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
                    },
                    contentDescription = null,
                    tint = if (entry.isDirectory) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!entry.isDirectory) {
                    val meta = buildList {
                        if (entry.size > 0L) add(formatFileSize(entry.size))
                        entry.modifiedAtEpochMs?.let { ms ->
                            add(
                                DateUtils.getRelativeTimeSpanString(
                                    ms,
                                    nowMs,
                                    DateUtils.MINUTE_IN_MILLIS,
                                ).toString(),
                            )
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
                }
            }
            when {
                entry.isDirectory -> {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
                !selectionMode && hasActions -> {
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
                            if (canStart) {
                                DropdownMenuItem(
                                    text = { Text("Start print") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onStartPrint()
                                    },
                                )
                            }
                            if (canDownload) {
                                DropdownMenuItem(
                                    text = { Text("Download") },
                                    leadingIcon = {
                                        Icon(Icons.Rounded.Download, contentDescription = null)
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        onDownload()
                                    },
                                )
                            }
                            if (canDelete) {
                                if (canStart || canDownload) HorizontalDivider()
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
                }
                else -> Spacer(modifier = Modifier.width(8.dp))
            }
        }
    }
}

private fun normalizePrinterPath(raw: String): String {
    val trimmed = raw.trim().trimEnd('/')
    return when {
        trimmed.isEmpty() -> "/"
        trimmed.startsWith('/') -> trimmed
        else -> "/$trimmed"
    }
}

private fun resolvedEntryPath(entry: PrinterFileEntry, currentDir: String): String {
    val raw = entry.path.trim()
    if (raw.isNotEmpty()) return raw
    val cleanDir = currentDir.trimEnd('/')
    val cleanName = entry.name.trimStart('/')
    return if (cleanDir.isEmpty()) "/$cleanName" else "$cleanDir/$cleanName"
}

private fun parentPrinterPath(path: String): String {
    val trimmed = normalizePrinterPath(path)
    if (trimmed == "/") return "/"
    val idx = trimmed.lastIndexOf('/')
    return if (idx <= 0) "/" else trimmed.substring(0, idx)
}

private fun parsePrinterPathSegments(path: String): List<Pair<String, String>> {
    val trimmed = path.trim().trim('/')
    if (trimmed.isEmpty()) return emptyList()
    val parts = trimmed.split('/').filter { it.isNotEmpty() }
    val out = ArrayList<Pair<String, String>>(parts.size)
    var acc = ""
    for (part in parts) {
        acc = "$acc/$part"
        out.add(part to acc)
    }
    return out
}

private fun isEntryPrintable(
    entry: PrinterFileEntry,
    supportedExtensions: List<String>,
): Boolean {
    if (entry.isDirectory) return false
    if (supportedExtensions.isEmpty()) return entry.isPrintable
    val lower = entry.name.lowercase(Locale.US)
    return supportedExtensions.any { ext ->
        val clean = ext.trim().lowercase(Locale.US)
        if (clean.isEmpty()) {
            false
        } else {
            val dotExt = if (clean.startsWith('.')) clean else ".$clean"
            lower.endsWith(dotExt)
        }
    }
}

internal fun isModelFilename(filename: String): Boolean {
    val lower = filename.lowercase(Locale.US)
    return lower.endsWith(".3mf") ||
        lower.endsWith(".stl") ||
        lower.endsWith(".obj") ||
        lower.endsWith(".step") ||
        lower.endsWith(".stp") ||
        lower.endsWith(".gcode") ||
        lower.endsWith(".bgcode")
}
