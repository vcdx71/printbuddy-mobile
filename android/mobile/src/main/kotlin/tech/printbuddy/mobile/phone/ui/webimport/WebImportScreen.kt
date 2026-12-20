package tech.printbuddy.mobile.phone.ui.webimport

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.LibraryFolder
import tech.printbuddy.mobile.phone.data.model.MakerWorldImportRequest
import tech.printbuddy.mobile.phone.data.model.MakerWorldInstance
import tech.printbuddy.mobile.phone.data.model.MakerWorldRecentImport
import tech.printbuddy.mobile.phone.data.model.MakerWorldResolvedModel
import tech.printbuddy.mobile.phone.data.model.MakerWorldStatus
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.ParsedImportUrl
import tech.printbuddy.mobile.phone.data.net.PublicDownloadException
import tech.printbuddy.mobile.phone.data.net.PublicFileDownloader
import tech.printbuddy.mobile.phone.data.net.WebImportUrl
import tech.printbuddy.mobile.phone.data.repo.streamRequestBody
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.files.resolveDocumentMeta
import tech.printbuddy.mobile.phone.ui.printers.hasPermission
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

private const val COLLAPSED_PLATES = 5

private enum class TransferPhase { IDLE, DOWNLOADING, UPLOADING }

private data class PendingFileTransfer(
    val downloadUrl: String,
    val pageUrl: String? = null,
    val filename: String,
    val mimeType: String? = null,
    val contentLength: Long = -1L,
    val cookieHeader: String? = null,
    val userAgent: String? = null,
    val localFile: File? = null,
    val contentUri: Uri? = null,
    val isZip: Boolean = WebImportUrl.isZipFilename(filename),
    val createFolderFromZip: Boolean = true,
) {
    val isLocal: Boolean get() = localFile != null || contentUri != null
    val host: String get() = downloadUrl.toHttpUrlOrNull()?.host.orEmpty()
    override fun toString(): String = "PendingFileTransfer(filename=$filename, isZip=$isZip, isLocal=$isLocal)"
}

private enum class FolderPickerTarget { MAKERWORLD, TRANSFER }

/**
 * MakerWorld and public-site URL import screen.
 *
 * Accepts pasted URLs, Android share-sheet intents, or an embedded sandboxed
 * browser:
 * - MakerWorld model URLs (and any future server-registered provider) resolve
 *   through `/api/v1/makerworld/resolve` and import directly on the server.
 * - Direct model/ZIP URLs and downloads captured from [WebImportBrowserDialog]
 *   download on-device via [PublicFileDownloader] (no Printbuddy credentials)
 *   and stream to `/api/v1/library/files` or `/api/v1/library/files/extract-zip`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebImportScreen(
    session: Session,
    currentUser: CurrentUser?,
    pendingSharedText: String?,
    pendingSharedUri: Uri? = null,
    pendingSharedMimeType: String? = null,
    pendingSharedNonce: Long,
    onConsumePendingShare: () -> Unit,
    onBack: () -> Unit,
    onOpenFiles: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val downloader = remember { PublicFileDownloader() }
    DisposableEffect(downloader) {
        onDispose { downloader.close() }
    }

    val authMode = session.profile.authMode
    val canViewMakerWorld = remember(currentUser, authMode) {
        hasPermission(currentUser, authMode, Permissions.MAKERWORLD_VIEW)
    }
    val canImportMakerWorld = remember(currentUser, authMode) {
        hasPermission(currentUser, authMode, Permissions.MAKERWORLD_IMPORT)
    }
    val canUploadLibrary = remember(currentUser, authMode) {
        hasPermission(currentUser, authMode, Permissions.LIBRARY_UPLOAD)
    }

    var urlInput by remember(session) { mutableStateOf("") }
    var mwStatus by remember(session) { mutableStateOf<MakerWorldStatus?>(null) }
    var mwStatusChecked by remember(session) { mutableStateOf(false) }
    var mwAvailable by remember(session) { mutableStateOf(true) }

    var resolving by remember(session) { mutableStateOf(false) }
    var resolveError by remember(session) { mutableStateOf<String?>(null) }
    var resolvedModel by remember(session) { mutableStateOf<MakerWorldResolvedModel?>(null) }
    var platesExpanded by remember(session) { mutableStateOf(false) }
    var mwFolderId by remember(session) { mutableStateOf<Int?>(null) }
    var archiveDetails by remember(session) { mutableStateOf(false) }
    var useCoverAsThumbnail by remember(session) { mutableStateOf(false) }
    var importingKeys by remember(session) { mutableStateOf<Set<Int>>(emptySet()) }
    var importedKeys by remember(session) { mutableStateOf<Set<Int>>(emptySet()) }

    var recentImports by remember(session) { mutableStateOf<List<MakerWorldRecentImport>>(emptyList()) }
    var recentLoading by remember(session) { mutableStateOf(false) }
    var recentNonce by remember(session) { mutableIntStateOf(0) }

    var writableFolders by remember(session) { mutableStateOf<List<Pair<LibraryFolder, Int>>>(emptyList()) }
    var folderPickerTarget by remember(session) { mutableStateOf<FolderPickerTarget?>(null) }

    var browserUrl by remember(session) { mutableStateOf<String?>(null) }
    var pendingTransfer by remember(session) { mutableStateOf<PendingFileTransfer?>(null) }
    var transferFolderId by remember(session) { mutableStateOf<Int?>(null) }
    var transferPhase by remember(session) { mutableStateOf(TransferPhase.IDLE) }
    var transferBytes by remember(session) { mutableStateOf(0L) }
    var transferTotal by remember(session) { mutableStateOf(-1L) }
    var transferError by remember(session) { mutableStateOf<String?>(null) }
    var transferJob by remember(session) { mutableStateOf<Job?>(null) }
    var resolveJob by remember(session) { mutableStateOf<Job?>(null) }
    var probeJob by remember(session) { mutableStateOf<Job?>(null) }
    var shareMetaJob by remember(session) { mutableStateOf<Job?>(null) }
    val latestTransferFile = remember(session) { AtomicReference<File?>(null) }

    fun isExternalFolderId(id: Int?): Boolean =
        id != null && writableFolders.firstOrNull { it.first.id == id }?.first?.isExternal == true

    fun replacePendingTransfer(next: PendingFileTransfer?) {
        val prevFile = latestTransferFile.getAndSet(next?.localFile)
        if (prevFile != null && prevFile != next?.localFile) {
            prevFile.delete()
        }
        pendingTransfer = next
        if (next?.isZip == true && isExternalFolderId(transferFolderId)) {
            transferFolderId = null
        }
    }

    DisposableEffect(session) {
        onDispose {
            transferJob?.cancel()
            resolveJob?.cancel()
            probeJob?.cancel()
            shareMetaJob?.cancel()
            latestTransferFile.getAndSet(null)?.delete()
        }
    }

    fun showSnack(message: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = actionLabel,
                duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) onAction?.invoke()
        }
    }

    fun folderLabel(id: Int?, defaultLabel: String): String {
        if (id == null) return defaultLabel
        return writableFolders.firstOrNull { it.first.id == id }?.first?.name ?: defaultLabel
    }

    fun refreshStatus() {
        if (!canViewMakerWorld) {
            mwStatus = null
            mwAvailable = false
            mwStatusChecked = true
            return
        }
        scope.launch {
            try {
                val status = session.makerWorld.getStatus()
                mwStatus = status
                mwAvailable = status != null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Leave mwAvailable unchanged on transient error so manual resolve still works.
            } finally {
                mwStatusChecked = true
            }
        }
    }

    LaunchedEffect(session, canViewMakerWorld) {
        refreshStatus()
        runCatching { session.files.listFolders() }.onSuccess { tree ->
            writableFolders = flattenWritableFolders(tree)
            if (pendingTransfer?.isZip == true &&
                tree.isNotEmpty() &&
                writableFolders.firstOrNull { it.first.id == transferFolderId }?.first?.isExternal == true
            ) {
                transferFolderId = null
            }
        }
    }

    LaunchedEffect(session, canViewMakerWorld, recentNonce) {
        if (!canViewMakerWorld) {
            recentImports = emptyList()
            return@LaunchedEffect
        }
        recentLoading = true
        try {
            recentImports = session.makerWorld.getRecentImports(limit = 15)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            recentImports = emptyList()
        } finally {
            recentLoading = false
        }
    }

    fun startDirectFileTransfer(url: String, fromBrowser: CapturedWebDownload? = null) {
        probeJob?.cancel()
        resolveJob?.cancel()
        shareMetaJob?.cancel()
        resolving = false
        resolveError = null
        resolvedModel = null
        transferError = null

        val initialName = fromBrowser?.filename ?: WebImportUrl.filenameFromUrlOrDisposition(url)
        replacePendingTransfer(
            PendingFileTransfer(
                downloadUrl = url,
                pageUrl = if (fromBrowser != null) fromBrowser.pageUrl else url,
                filename = initialName,
                mimeType = fromBrowser?.mimeType,
                contentLength = fromBrowser?.contentLength ?: -1L,
                cookieHeader = fromBrowser?.cookieHeader,
                userAgent = fromBrowser?.userAgent,
                localFile = fromBrowser?.localFile,
                isZip = WebImportUrl.isZipFilename(initialName),
            ),
        )

        if (fromBrowser == null) {
            probeJob = scope.launch {
                val probed = runCatching { downloader.probe(url, session.api.baseUrl) }.getOrNull()
                    ?: return@launch
                if (probed.isHtml) {
                    replacePendingTransfer(null)
                    browserUrl = probed.finalUrl
                    return@launch
                }
                val current = pendingTransfer ?: return@launch
                if (current.downloadUrl == url && transferPhase == TransferPhase.IDLE) {
                    replacePendingTransfer(
                        current.copy(
                            filename = probed.filename,
                            mimeType = probed.contentType ?: current.mimeType,
                            contentLength = if (probed.contentLength > 0L) probed.contentLength else current.contentLength,
                            isZip = WebImportUrl.isZipFilename(probed.filename),
                        ),
                    )
                }
            }
        }
    }

    fun startSharedFileTransfer(uri: Uri, mimeType: String?) {
        focusManager.clearFocus()
        if (!uri.scheme.equals("content", ignoreCase = true)) {
            resolveError = "Only content:// file shares are supported."
            return
        }
        probeJob?.cancel()
        resolveJob?.cancel()
        shareMetaJob?.cancel()
        resolving = false
        resolveError = null
        resolvedModel = null
        transferError = null
        browserUrl = null
        urlInput = ""

        shareMetaJob = scope.launch {
            val (rawName, size, resolvedMime) = withContext(Dispatchers.IO) {
                val (name, len) = resolveDocumentMeta(context, uri, fallbackName = "model")
                val mime = mimeType?.trim()?.takeIf { it.isNotEmpty() }
                    ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
                Triple(name, len, mime)
            }
            val filename = WebImportUrl.sanitizeFilename(rawName, resolvedMime)
            replacePendingTransfer(
                PendingFileTransfer(
                    downloadUrl = uri.toString(),
                    pageUrl = null,
                    filename = filename,
                    mimeType = resolvedMime,
                    contentLength = size ?: -1L,
                    contentUri = uri,
                    isZip = WebImportUrl.isZipFilename(filename),
                ),
            )
        }
    }

    fun resolveOnServer(url: String, openBrowserIfUnsupported: Boolean) {
        resolveJob?.cancel()
        probeJob?.cancel()
        shareMetaJob?.cancel()
        resolveError = null
        resolvedModel = null
        replacePendingTransfer(null)
        platesExpanded = false
        importedKeys = emptySet()

        if (!canViewMakerWorld) {
            if (openBrowserIfUnsupported) {
                browserUrl = url
            } else {
                resolveError = "Your account does not have permission to resolve MakerWorld URLs."
            }
            return
        }

        resolving = true
        resolveJob = scope.launch {
            try {
                val model = session.makerWorld.resolve(url)
                resolvedModel = model
                mwAvailable = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                val unsupported = e.statusCode in setOf(400, 403, 404, 405, 501) || e.isRouteAbsent
                if (openBrowserIfUnsupported && unsupported) {
                    browserUrl = url
                } else {
                    resolveError = e.detail?.takeIf { it.isNotBlank() }
                        ?: e.message
                        ?: "Could not resolve that URL."
                }
            } catch (e: Throwable) {
                if (openBrowserIfUnsupported) {
                    browserUrl = url
                } else {
                    resolveError = e.message?.takeIf { it.isNotBlank() } ?: "Could not resolve that URL."
                }
            } finally {
                resolving = false
            }
        }
    }

    fun submitUrl(raw: String) {
        focusManager.clearFocus()
        when (val parsed = WebImportUrl.parseInput(raw, serverBaseUrl = session.api.baseUrl)) {
            is ParsedImportUrl.Rejected -> {
                resolveError = WebImportUrl.rejectionMessage(parsed.reason)
                return
            }
            is ParsedImportUrl.Valid -> {
                val url = parsed.url
                urlInput = url
                browserUrl = null
                when {
                    WebImportUrl.isDirectModelUrl(url) -> startDirectFileTransfer(url)
                    WebImportUrl.isMakerWorldModelUrl(url) -> resolveOnServer(url, openBrowserIfUnsupported = false)
                    WebImportUrl.isMakerWorldHost(url) -> {
                        resolveError = null
                        browserUrl = url
                    }
                    canViewMakerWorld && mwAvailable -> resolveOnServer(url, openBrowserIfUnsupported = true)
                    else -> {
                        resolveError = null
                        browserUrl = url
                    }
                }
            }
        }
    }

    LaunchedEffect(pendingSharedNonce) {
        if (pendingSharedNonce == 0L) return@LaunchedEffect
        val uri = pendingSharedUri
        val mime = pendingSharedMimeType
        val text = pendingSharedText
        if (uri == null && text == null) return@LaunchedEffect
        onConsumePendingShare()
        if (uri != null) {
            startSharedFileTransfer(uri, mime)
        } else if (text != null) {
            submitUrl(text)
        }
    }

    fun importMakerWorldPlate(model: MakerWorldResolvedModel, plate: MakerWorldInstance) {
        if (!canImportMakerWorld) {
            showSnack("Your account does not have permission to import MakerWorld models.")
            return
        }
        val status = mwStatus
        if (mwStatusChecked && status != null && !status.canDownload) {
            showSnack("Sign in to Bambu Cloud in the Printbuddy web UI to download MakerWorld models.")
            return
        }
        val key = plate.stableKey
        if (key in importingKeys) return
        importingKeys = importingKeys + key
        scope.launch {
            try {
                val res = session.makerWorld.importModel(
                    MakerWorldImportRequest(
                        modelId = model.modelId,
                        profileId = plate.profileId,
                        folderId = mwFolderId,
                        archiveDetails = archiveDetails,
                        archiveImageCount = if (archiveDetails) 1 else 0,
                        useCoverAsThumbnail = archiveDetails && useCoverAsThumbnail,
                    ),
                )
                importedKeys = importedKeys + key
                recentNonce++
                val label = when {
                    res.wasExisting -> "Already in Library: ${res.filename}"
                    res.sourceArchive?.warning != null -> "Imported ${res.filename} (${res.sourceArchive.warning})"
                    else -> "Imported ${res.filename}"
                }
                showSnack(label, actionLabel = "Library", onAction = onOpenFiles)
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                val msg = e.detail?.takeIf { it.isNotBlank() } ?: e.message ?: "Import failed."
                showSnack(msg)
                if (e.statusCode == 401) refreshStatus()
            } catch (e: Throwable) {
                showSnack(e.message ?: "Import failed.")
            } finally {
                importingKeys = importingKeys - key
            }
        }
    }

    fun executeTransfer() {
        val transfer = pendingTransfer ?: return
        if (!canUploadLibrary) {
            transferError = "Your account does not have permission to upload files to the Library."
            return
        }
        if (transferPhase != TransferPhase.IDLE) return
        val localFile = transfer.localFile
        if (localFile != null && !localFile.exists()) {
            replacePendingTransfer(null)
            showSnack("Captured file is no longer available. Please download it again.")
            return
        }
        val targetFolderId = transferFolderId
        if (transfer.isZip && isExternalFolderId(targetFolderId)) {
            transferFolderId = null
            transferError = "Cannot extract ZIP directly into an external folder. Choose a managed Library folder."
            return
        }

        probeJob?.cancel()
        transferError = null
        transferBytes = 0L
        transferTotal = transfer.contentLength
        transferPhase = if (transfer.isLocal) TransferPhase.UPLOADING else TransferPhase.DOWNLOADING

        transferJob = scope.launch {
            var downloadedFile: File? = null
            try {
                val contentUri = transfer.contentUri
                if (contentUri != null) {
                    if (transfer.isZip) {
                        val result = withContext(Dispatchers.IO) {
                            session.files.extractZip(
                                contentResolver = context.contentResolver,
                                uri = contentUri,
                                fileName = transfer.filename,
                                folderId = targetFolderId,
                                preserveStructure = true,
                                createFolderFromZip = transfer.createFolderFromZip,
                                contentType = transfer.mimeType ?: "application/zip",
                                contentLength = transfer.contentLength.takeIf { it >= 0L },
                                onProgress = { written, total ->
                                    transferBytes = written
                                    transferTotal = total
                                },
                            )
                        }
                        replacePendingTransfer(null)
                        val msg = if (result.errors.isEmpty()) {
                            "Extracted ${result.extracted} file${if (result.extracted == 1) "" else "s"} from ${transfer.filename}"
                        } else {
                            "Extracted ${result.extracted} file${if (result.extracted == 1) "" else "s"} (${result.errors.size} skipped)"
                        }
                        showSnack(msg, actionLabel = "Library", onAction = onOpenFiles)
                    } else {
                        val uploaded = withContext(Dispatchers.IO) {
                            session.files.uploadFile(
                                contentResolver = context.contentResolver,
                                uri = contentUri,
                                fileName = transfer.filename,
                                folderId = targetFolderId,
                                contentType = transfer.mimeType,
                                contentLength = transfer.contentLength.takeIf { it >= 0L },
                                onProgress = { written, total ->
                                    transferBytes = written
                                    transferTotal = total
                                },
                            )
                        }
                        replacePendingTransfer(null)
                        showSnack(
                            "Imported ${uploaded?.filename ?: transfer.filename}",
                            actionLabel = "Library",
                            onAction = onOpenFiles,
                        )
                    }
                    return@launch
                }

                val uploadFile: File
                val uploadFilename: String
                val uploadContentType: String?
                val uploadByteCount: Long
                if (localFile != null) {
                    uploadFile = localFile
                    uploadFilename = transfer.filename
                    uploadContentType = transfer.mimeType
                    uploadByteCount = withContext(Dispatchers.IO) { localFile.length() }
                } else {
                    val downloaded = downloader.downloadToTempFile(
                        url = transfer.downloadUrl,
                        cacheDir = context.cacheDir,
                        serverBaseUrl = session.api.baseUrl,
                        suggestedFilename = transfer.filename,
                        cookieHeader = transfer.cookieHeader,
                        userAgent = transfer.userAgent,
                        onProgress = { read, total ->
                            transferBytes = read
                            transferTotal = total
                        },
                    )
                    downloadedFile = downloaded.file
                    uploadFile = downloaded.file
                    uploadFilename = downloaded.filename
                    uploadContentType = downloaded.contentType
                    uploadByteCount = downloaded.byteCount
                }

                val isZip = WebImportUrl.isZipFilename(uploadFilename)
                if (isZip && isExternalFolderId(targetFolderId)) {
                    transferFolderId = null
                    transferError = "Cannot extract ZIP directly into an external folder. Choose a managed Library folder."
                    return@launch
                }

                transferPhase = TransferPhase.UPLOADING
                transferBytes = 0L
                transferTotal = uploadByteCount

                if (isZip) {
                    val result = withContext(Dispatchers.IO) {
                        FileInputStream(uploadFile).use { stream ->
                            val body = streamRequestBody(
                                inputStream = stream,
                                contentType = uploadContentType ?: "application/zip",
                                contentLength = uploadByteCount,
                                onProgress = { written, total ->
                                    transferBytes = written
                                    transferTotal = total
                                },
                            )
                            session.files.extractZip(
                                body = body,
                                fileName = uploadFilename,
                                folderId = targetFolderId,
                                preserveStructure = true,
                                createFolderFromZip = transfer.createFolderFromZip,
                            )
                        }
                    }
                    replacePendingTransfer(null)
                    val msg = if (result.errors.isEmpty()) {
                        "Extracted ${result.extracted} file${if (result.extracted == 1) "" else "s"} from $uploadFilename"
                    } else {
                        "Extracted ${result.extracted} file${if (result.extracted == 1) "" else "s"} (${result.errors.size} skipped)"
                    }
                    showSnack(msg, actionLabel = "Library", onAction = onOpenFiles)
                } else {
                    val uploaded = withContext(Dispatchers.IO) {
                        FileInputStream(uploadFile).use { stream ->
                            val body = streamRequestBody(
                                inputStream = stream,
                                contentType = uploadContentType,
                                contentLength = uploadByteCount,
                                onProgress = { written, total ->
                                    transferBytes = written
                                    transferTotal = total
                                },
                            )
                            session.files.uploadFile(
                                body = body,
                                fileName = uploadFilename,
                                folderId = targetFolderId,
                            )
                        }
                    }
                    val sourcePage = transfer.pageUrl
                    if (uploaded != null && !sourcePage.isNullOrBlank()) {
                        runCatching { session.files.updateFile(uploaded.id, externalUrl = sourcePage) }
                    }
                    replacePendingTransfer(null)
                    showSnack(
                        "Imported ${uploaded?.filename ?: uploadFilename}",
                        actionLabel = "Library",
                        onAction = onOpenFiles,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: PublicDownloadException) {
                transferError = e.message ?: "Download failed."
            } catch (e: ApiException) {
                transferError = e.detail?.takeIf { it.isNotBlank() } ?: e.message ?: "Upload failed."
            } catch (e: Throwable) {
                transferError = e.message?.takeIf { it.isNotBlank() } ?: "Import failed."
            } finally {
                // Only delete temp files fetched inside this attempt; captured localFiles stay until dismissed/replaced/succeeded for retry.
                downloadedFile?.delete()
                transferPhase = TransferPhase.IDLE
                transferJob = null
            }
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Web import") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { browserUrl = WebImportUrl.MAKERWORLD_HOME }) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = "Browse MakerWorld",
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "browse_and_paste") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { browserUrl = WebImportUrl.MAKERWORLD_HOME },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text("Browse MakerWorld")
                    }

                    Text(
                        text = "Or paste (or share from any app) an HTTPS link to MakerWorld or another public 3D model site, or share/open a .3mf, .stl, .gcode, .step, or .zip file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = urlInput,
                            onValueChange = {
                                urlInput = it
                                if (resolveError != null) resolveError = null
                            },
                            placeholder = { Text("https://…") },
                            leadingIcon = {
                                Icon(imageVector = Icons.Rounded.Link, contentDescription = null)
                            },
                            trailingIcon = if (urlInput.isNotEmpty()) {
                                {
                                    IconButton(onClick = {
                                        urlInput = ""
                                        resolveError = null
                                    }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Clear URL",
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go,
                            ),
                            keyboardActions = KeyboardActions(onGo = { submitUrl(urlInput) }),
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(
                            onClick = { submitUrl(urlInput) },
                            enabled = !resolving && urlInput.isNotBlank(),
                        ) {
                            if (resolving) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp),
                                )
                            } else {
                                Text("Go")
                            }
                        }
                    }
                }
            }

            val status = mwStatus
            if (mwStatusChecked && status != null && !status.canDownload) {
                item(key = "cloud_banner") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                text = if (status.signInExpired) {
                                    "Bambu Cloud sign-in expired. Sign in again in the Printbuddy web UI to download MakerWorld models."
                                } else {
                                    "Sign in to Bambu Cloud in the Printbuddy web UI to download MakerWorld models."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { openExternalUrl(context, session.profile.baseUrl, ::showSnack) }) {
                                Text("Web UI")
                            }
                        }
                    }
                }
            }

            val err = resolveError
            if (err != null) {
                item(key = "resolve_error") {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            if (urlInput.isNotBlank() && !resolving) {
                                TextButton(onClick = { submitUrl(urlInput) }) {
                                    Text("Retry")
                                }
                            }
                        }
                    }
                }
            }

            val transfer = pendingTransfer
            if (transfer != null) {
                item(key = "pending_transfer") {
                    FileTransferCard(
                        transfer = transfer,
                        folderName = folderLabel(transferFolderId, "Library root"),
                        phase = transferPhase,
                        bytes = transferBytes,
                        totalBytes = transferTotal,
                        error = transferError,
                        canUpload = canUploadLibrary,
                        onPickFolder = { folderPickerTarget = FolderPickerTarget.TRANSFER },
                        onToggleCreateFolder = { enabled ->
                            replacePendingTransfer(transfer.copy(createFolderFromZip = enabled))
                        },
                        onStart = ::executeTransfer,
                        onCancel = {
                            if (transferPhase != TransferPhase.IDLE) {
                                transferJob?.cancel()
                            } else {
                                probeJob?.cancel()
                                replacePendingTransfer(null)
                                transferError = null
                            }
                        },
                        onOpenInBrowser = if (transfer.pageUrl != null) {
                            { browserUrl = transfer.pageUrl }
                        } else {
                            null
                        },
                    )
                }
            }

            val model = resolvedModel
            if (model != null) {
                item(key = "resolved_model_${model.modelId}_${model.profileId}") {
                    ResolvedMakerWorldCard(
                        model = model,
                        imageLoader = session.imageLoader,
                        coverThumbUrl = session.makerWorld.thumbnailUrl(model.design.coverUrl),
                        plateThumbUrl = { plate -> session.makerWorld.thumbnailUrl(plate.coverUrl) },
                        folderName = folderLabel(mwFolderId, "MakerWorld (default)"),
                        archiveDetails = archiveDetails,
                        useCoverAsThumbnail = useCoverAsThumbnail,
                        expanded = platesExpanded,
                        importingKeys = importingKeys,
                        importedKeys = importedKeys,
                        canImport = canImportMakerWorld && (mwStatus?.canDownload != false),
                        onPickFolder = { folderPickerTarget = FolderPickerTarget.MAKERWORLD },
                        onToggleArchive = {
                            archiveDetails = it
                            if (!it) useCoverAsThumbnail = false
                        },
                        onToggleCoverThumb = { useCoverAsThumbnail = it },
                        onToggleExpanded = { platesExpanded = !platesExpanded },
                        onImport = { plate -> importMakerWorldPlate(model, plate) },
                    )
                }
            }

            if (canViewMakerWorld && mwAvailable) {
                item(key = "recent_header") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                    ) {
                        Text(
                            text = "Recent MakerWorld imports",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        IconButton(
                            onClick = { recentNonce++ },
                            enabled = !recentLoading,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh recent imports",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                when {
                    recentLoading && recentImports.isEmpty() -> item(key = "recent_loading") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                    }
                    recentImports.isEmpty() -> item(key = "recent_empty") {
                        Text(
                            text = "No MakerWorld imports yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    else -> items(recentImports, key = { "recent_${it.libraryFileId}" }) { item ->
                        RecentImportRow(
                            item = item,
                            thumbnailUrl = if (item.hasThumbnail) session.files.thumbnailUrl(item.libraryFileId) else null,
                            imageLoader = session.imageLoader,
                            onClick = onOpenFiles,
                            onOpenSource = item.sourceUrl?.let { src ->
                                { openExternalUrl(context, src, ::showSnack) }
                            },
                        )
                    }
                }
            }
        }
    }

    val openBrowser = browserUrl
    if (openBrowser != null) {
        WebImportBrowserDialog(
            initialUrl = openBrowser,
            serverBaseUrl = session.api.baseUrl,
            onPickMakerWorldUrl = { picked ->
                browserUrl = null
                urlInput = picked
                resolveOnServer(picked, openBrowserIfUnsupported = false)
            },
            onCaptureDownload = { captured ->
                browserUrl = null
                if (captured.localFile != null) {
                    captured.pageUrl?.let { urlInput = it }
                } else {
                    urlInput = captured.pageUrl ?: captured.downloadUrl
                }
                startDirectFileTransfer(captured.downloadUrl, fromBrowser = captured)
            },
            onDismiss = { browserUrl = null },
        )
    }

    val target = folderPickerTarget
    if (target != null) {
        val selectedId = if (target == FolderPickerTarget.MAKERWORLD) mwFolderId else transferFolderId
        val defaultLabel = if (target == FolderPickerTarget.MAKERWORLD) "MakerWorld (default)" else "Library root"
        val excludeExternal = target == FolderPickerTarget.TRANSFER && pendingTransfer?.isZip == true
        val eligibleFolders = if (excludeExternal) {
            writableFolders.filterNot { it.first.isExternal }
        } else {
            writableFolders
        }
        ImportFolderPickerDialog(
            title = "Destination folder",
            defaultLabel = defaultLabel,
            folders = eligibleFolders,
            selectedFolderId = selectedId,
            onSelect = { chosen ->
                if (target == FolderPickerTarget.MAKERWORLD) {
                    mwFolderId = chosen
                } else {
                    transferFolderId = chosen
                }
                folderPickerTarget = null
            },
            onDismiss = { folderPickerTarget = null },
        )
    }
}

@Composable
private fun FileTransferCard(
    transfer: PendingFileTransfer,
    folderName: String,
    phase: TransferPhase,
    bytes: Long,
    totalBytes: Long,
    error: String?,
    canUpload: Boolean,
    onPickFolder: () -> Unit,
    onToggleCreateFolder: (Boolean) -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onOpenInBrowser: (() -> Unit)?,
) {
    val busy = phase != TransferPhase.IDLE
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Text(
                text = if (transfer.isZip) "Import ZIP archive" else "Import file",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = transfer.filename,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                when {
                    transfer.contentUri != null -> add("Shared file")
                    transfer.host.isNotEmpty() -> add(transfer.host)
                    transfer.localFile != null -> {
                        add(transfer.pageUrl?.toHttpUrlOrNull()?.host?.takeIf { it.isNotEmpty() } ?: "Captured download")
                    }
                }
                if (transfer.contentLength > 0L) add(WebImportUrl.formatBytes(transfer.contentLength))
            }.joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (!WebImportUrl.isImportableModelFilename(transfer.filename)) {
                Text(
                    text = "Unrecognized file extension — Printbuddy may reject non-model files.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            FolderSelectorRow(
                label = folderName,
                enabled = !busy,
                onClick = onPickFolder,
            )

            if (transfer.isZip) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Create folder from ZIP name",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = transfer.createFolderFromZip,
                        onCheckedChange = onToggleCreateFolder,
                        enabled = !busy,
                    )
                }
            }

            if (busy) {
                val statusText = when (phase) {
                    TransferPhase.DOWNLOADING -> if (totalBytes > 0L) {
                        "Downloading… ${WebImportUrl.formatBytes(bytes)} / ${WebImportUrl.formatBytes(totalBytes)}"
                    } else if (bytes > 0L) {
                        "Downloading… ${WebImportUrl.formatBytes(bytes)}"
                    } else {
                        "Downloading…"
                    }
                    TransferPhase.UPLOADING -> if (totalBytes > 0L) {
                        val pct = ((bytes * 100L) / totalBytes).coerceIn(0L, 100L)
                        if (transfer.isZip) "Uploading & extracting… $pct%" else "Uploading to Library… $pct%"
                    } else {
                        if (transfer.isZip) "Uploading & extracting…" else "Uploading to Library…"
                    }
                    TransferPhase.IDLE -> ""
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (totalBytes > 0L) {
                    LinearProgressIndicator(
                        progress = { (bytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            if (error != null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                modifier = Modifier.fillMaxWidth(),
            ) {
                OutlinedButton(onClick = onCancel) {
                    Text(if (busy) "Cancel" else "Dismiss")
                }
                if (error != null && onOpenInBrowser != null && !busy) {
                    OutlinedButton(onClick = onOpenInBrowser) {
                        Text("Browser")
                    }
                }
                Button(
                    onClick = onStart,
                    enabled = !busy && canUpload,
                ) {
                    Icon(
                        imageVector = if (transfer.isLocal) Icons.Rounded.UploadFile else Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize),
                    )
                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                    val actionLabel = when {
                        transfer.isLocal && transfer.isZip -> "Upload & extract"
                        transfer.isLocal -> "Upload to Library"
                        transfer.isZip -> "Download & extract"
                        else -> "Download & import"
                    }
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun ResolvedMakerWorldCard(
    model: MakerWorldResolvedModel,
    imageLoader: ImageLoader,
    coverThumbUrl: String?,
    plateThumbUrl: (MakerWorldInstance) -> String?,
    folderName: String,
    archiveDetails: Boolean,
    useCoverAsThumbnail: Boolean,
    expanded: Boolean,
    importingKeys: Set<Int>,
    importedKeys: Set<Int>,
    canImport: Boolean,
    onPickFolder: () -> Unit,
    onToggleArchive: (Boolean) -> Unit,
    onToggleCoverThumb: (Boolean) -> Unit,
    onToggleExpanded: () -> Unit,
    onImport: (MakerWorldInstance) -> Unit,
) {
    val selected = model.selectedInstance
    val others = remember(model) {
        if (selected == null) model.instances else model.instances.filter { it !== selected }
    }
    val initialShown = if (selected == null) COLLAPSED_PLATES else 0
    val overflowing = others.size > initialShown
    val visibleOthers = if (expanded || !overflowing) others else others.take(initialShown)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                ImportThumbnail(
                    url = coverThumbUrl,
                    imageLoader = imageLoader,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = model.design.title ?: "MakerWorld #${model.modelId}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = buildList {
                        model.design.creatorName?.let { add("by $it") }
                        val count = model.instances.size
                        add("$count ${if (count == 1) "profile" else "profiles"}")
                    }.joinToString(" · ")
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (model.alreadyImportedLibraryIds.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = "Already in Library",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            FolderSelectorRow(label = folderName, enabled = true, onClick = onPickFolder)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Archive description & cover",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                Switch(checked = archiveDetails, onCheckedChange = onToggleArchive)
            }
            if (archiveDetails) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Use cover as Library thumbnail",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = useCoverAsThumbnail, onCheckedChange = onToggleCoverThumb)
                }
            }

            HorizontalDivider()

            if (model.instances.isEmpty()) {
                Text(
                    text = "No downloadable profiles were returned for this model.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                if (selected != null) {
                    val key = selected.stableKey
                    PlateRow(
                        plate = selected,
                        thumbUrl = plateThumbUrl(selected),
                        imageLoader = imageLoader,
                        highlighted = true,
                        importing = key in importingKeys,
                        imported = key in importedKeys,
                        canImport = canImport,
                        onImport = { onImport(selected) },
                    )
                }
                for (plate in visibleOthers) {
                    val key = plate.stableKey
                    PlateRow(
                        plate = plate,
                        thumbUrl = plateThumbUrl(plate),
                        imageLoader = imageLoader,
                        highlighted = false,
                        importing = key in importingKeys,
                        imported = key in importedKeys,
                        canImport = canImport,
                        onImport = { onImport(plate) },
                    )
                }
                if (overflowing) {
                    TextButton(onClick = onToggleExpanded) {
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (expanded) "Show fewer" else "Show all ${model.instances.size} profiles")
                    }
                }
            }
        }
    }
}

@Composable
private fun PlateRow(
    plate: MakerWorldInstance,
    thumbUrl: String?,
    imageLoader: ImageLoader,
    highlighted: Boolean,
    importing: Boolean,
    imported: Boolean,
    canImport: Boolean,
    onImport: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(10.dp),
        ) {
            ImportThumbnail(
                url = thumbUrl,
                imageLoader = imageLoader,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
            Column(modifier = Modifier.weight(1f)) {
                if (highlighted) {
                    Text(
                        text = "Linked profile",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = plate.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (imported) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = "Imported",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            } else {
                FilledTonalButton(
                    onClick = onImport,
                    enabled = canImport && !importing,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    if (importing) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Import")
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentImportRow(
    item: MakerWorldRecentImport,
    thumbnailUrl: String?,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onOpenSource: (() -> Unit)?,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            ImportThumbnail(
                url = thumbnailUrl,
                imageLoader = imageLoader,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.filename,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val date = item.createdAt?.let { DateTimeUtils.parseUtcEpochMillis(it) }
                if (date != null) {
                    Text(
                        text = android.text.format.DateUtils.getRelativeTimeSpanString(date).toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (onOpenSource != null) {
                IconButton(onClick = onOpenSource) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = "Open source",
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderSelectorRow(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ImportFolderPickerDialog(
    title: String,
    defaultLabel: String,
    folders: List<Pair<LibraryFolder, Int>>,
    selectedFolderId: Int?,
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ImportFolderOption(
                    label = defaultLabel,
                    depth = 0,
                    selected = selectedFolderId == null,
                    onClick = { onSelect(null) },
                )
                for ((folder, depth) in folders) {
                    ImportFolderOption(
                        label = folder.name,
                        depth = depth + 1,
                        selected = selectedFolderId == folder.id,
                        onClick = { onSelect(folder.id) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@Composable
private fun ImportFolderOption(
    label: String,
    depth: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(start = (depth.coerceAtMost(5) * 14).dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ImportThumbnail(
    url: String?,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    var loaded by remember(url) { mutableStateOf(false) }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (!loaded) {
            Icon(
                imageVector = Icons.Rounded.ViewInAr,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                imageLoader = imageLoader,
                contentScale = ContentScale.Crop,
                onSuccess = { loaded = true },
                onError = { loaded = false },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private fun flattenWritableFolders(roots: List<LibraryFolder>): List<Pair<LibraryFolder, Int>> {
    val out = ArrayList<Pair<LibraryFolder, Int>>()
    val byId = roots.associateBy { it.id }
    val hasNested = roots.any { it.children.isNotEmpty() }
    val visited = HashSet<Int>()

    fun visit(folder: LibraryFolder, depth: Int) {
        if (!visited.add(folder.id)) return
        if (folder.canWrite && !folder.externalReadonly) {
            out.add(folder to depth)
        }
        val kids = if (hasNested) {
            folder.children
        } else {
            roots.filter { it.parentId == folder.id }
        }
        kids.sortedBy { it.name.lowercase(Locale.US) }.forEach { visit(it, depth + 1) }
    }

    val topLevel = if (hasNested) {
        roots
    } else {
        roots.filter { it.parentId == null || it.parentId !in byId }
    }
    topLevel.sortedBy { it.name.lowercase(Locale.US) }.forEach { visit(it, 0) }
    return out
}

internal fun openExternalUrl(
    context: Context,
    url: String,
    onError: (String) -> Unit,
) {
    val parsed = url.trim().toHttpUrlOrNull()
    if (parsed == null) {
        onError("Invalid link.")
        return
    }
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(parsed.toString())))
    }.onFailure {
        onError("Could not open browser.")
    }
}
