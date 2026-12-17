package tech.printbuddy.mobile.phone.ui.webimport

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.ByteString.Companion.decodeBase64
import org.json.JSONObject
import tech.printbuddy.mobile.phone.bg.EdgeCookies
import tech.printbuddy.mobile.phone.data.net.ParsedImportUrl
import tech.printbuddy.mobile.phone.data.net.PublicDownloadException
import tech.printbuddy.mobile.phone.data.net.PublicFileDownloader
import tech.printbuddy.mobile.phone.data.net.WebImportUrl
import tech.printbuddy.mobile.phone.ui.common.LoadingState
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * Download triggered by the user tapping a file link inside [WebImportBrowserDialog].
 *
 * [cookieHeader] is redacted in [toString], kept only in memory for the single
 * transfer, and stripped on cross-host redirects by `PublicFileDownloader`.
 * When [localFile] is non-null (captured from a `blob:` or `data:` download),
 * ownership of the temp file transfers to the receiver to delete when done.
 */
data class CapturedWebDownload(
    val downloadUrl: String,
    val pageUrl: String?,
    val filename: String,
    val mimeType: String?,
    val contentLength: Long,
    val cookieHeader: String?,
    val userAgent: String?,
    val localFile: File? = null,
) {
    override fun toString(): String =
        "CapturedWebDownload(filename=$filename, contentLength=$contentLength, mimeType=$mimeType, hasLocalFile=${localFile != null})"
}

/**
 * Sandboxed full-screen WebView for browsing public HTTPS 3D model websites.
 *
 * - Clears the shared WebView cookie store before opening and on exit so no
 *   Printbuddy or Cloudflare Access session cookies are ever exposed.
 * - Blocks `http://`, non-HTTP schemes, embedded-credential URLs, private/local
 *   hosts, and the configured Printbuddy server host on every main-frame load.
 * - Always cancels TLS errors (`SslErrorHandler.cancel()`).
 * - Intercepts file downloads via [DownloadListener] and offers a bottom action
 *   button whenever the user views a MakerWorld model page (`/models/<id>`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebImportBrowserDialog(
    initialUrl: String,
    serverBaseUrl: String,
    onPickMakerWorldUrl: (String) -> Unit,
    onCaptureDownload: (CapturedWebDownload) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val currentOnPickMw by rememberUpdatedState(onPickMakerWorldUrl)
    val currentOnCaptureState = rememberUpdatedState(onCaptureDownload)
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    var cookiesCleared by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember(initialUrl) { mutableStateOf(initialUrl) }
    var pageTitle by remember(initialUrl) { mutableStateOf("") }
    var loadProgress by remember(initialUrl) { mutableIntStateOf(0) }
    var canGoBack by remember(initialUrl) { mutableStateOf(false) }
    var canGoForward by remember(initialUrl) { mutableStateOf(false) }
    var blobCaptureProgress by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var dataDecodeJob by remember { mutableStateOf<Job?>(null) }
    val disposed = remember { AtomicBoolean(false) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    fun showBlocked(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    val blobBridge = remember(context.cacheDir) {
        BlobDownloadBridge(
            cacheDir = context.cacheDir,
            dispatch = { block -> mainHandler.post(block) },
            onProgress = { written, total ->
                if (!disposed.get()) {
                    blobCaptureProgress = written to total
                }
            },
            onComplete = { completed ->
                if (disposed.get()) {
                    completed.file.delete()
                } else {
                    blobCaptureProgress = null
                    currentOnCaptureState.value(
                        CapturedWebDownload(
                            downloadUrl = completed.downloadUrl,
                            pageUrl = completed.pageUrl,
                            filename = completed.filename,
                            mimeType = completed.mimeType,
                            contentLength = completed.byteCount,
                            cookieHeader = null,
                            userAgent = null,
                            localFile = completed.file,
                        ),
                    )
                }
            },
            onError = { message ->
                if (!disposed.get()) {
                    blobCaptureProgress = null
                    showBlocked(message)
                }
            },
        )
    }

    LaunchedEffect(Unit) {
        suspendCancellableCoroutine<Unit> { cont ->
            EdgeCookies.clear {
                if (cont.isActive) cont.resume(Unit)
            }
        }
        cookiesCleared = true
    }

    DisposableEffect(Unit) {
        onDispose {
            disposed.set(true)
            dataDecodeJob?.cancel()
            dataDecodeJob = null
            blobBridge.cancel()
            webViewRef?.let(::destroyImportWebView)
            webViewRef = null
            EdgeCookies.clear()
        }
    }

    val isMakerWorldModel = WebImportUrl.isMakerWorldModelUrl(currentUrl)
    val hostSubtitle = remember(currentUrl) {
        currentUrl.toHttpUrlOrNull()?.host.orEmpty()
    }

    Dialog(
        onDismissRequest = { currentOnDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
    ) {
        BackHandler {
            val wv = webViewRef
            if (wv != null && wv.canGoBack()) {
                wv.goBack()
            } else {
                currentOnDismiss()
            }
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Column {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = { currentOnDismiss() }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close browser",
                                )
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = pageTitle.ifBlank { hostSubtitle.ifBlank { "Web import" } },
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (hostSubtitle.isNotEmpty() && pageTitle.isNotBlank()) {
                                    Text(
                                        text = hostSubtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { webViewRef?.goBack() },
                                enabled = canGoBack,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                )
                            }
                            IconButton(
                                onClick = { webViewRef?.goForward() },
                                enabled = canGoForward,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = "Forward",
                                )
                            }
                            IconButton(onClick = { webViewRef?.reload() }) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Reload",
                                )
                            }
                            IconButton(
                                onClick = {
                                    when (val checked = WebImportUrl.validateUrl(currentUrl, serverBaseUrl)) {
                                        is ParsedImportUrl.Valid -> openExternalUrl(context, checked.url, ::showBlocked)
                                        is ParsedImportUrl.Rejected -> showBlocked(WebImportUrl.rejectionMessage(checked.reason))
                                    }
                                },
                                enabled = WebImportUrl.validateUrl(currentUrl, serverBaseUrl) is ParsedImportUrl.Valid,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open in browser",
                                )
                            }
                        },
                    )
                    if (loadProgress in 1..99) {
                        LinearProgressIndicator(
                            progress = { loadProgress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            bottomBar = {
                AnimatedVisibility(
                    visible = isMakerWorldModel,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Surface(tonalElevation = 3.dp) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Button(
                                onClick = { currentOnPickMw(currentUrl) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                Text("Import from MakerWorld")
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (!cookiesCleared) {
                    LoadingState(modifier = Modifier.fillMaxSize())
                } else {
                    key(initialUrl) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                    )
                                    configureImportWebSettings(settings)
                                    val cm = CookieManager.getInstance()
                                    cm.setAcceptCookie(true)
                                    cm.setAcceptThirdPartyCookies(this, false)
                                    addJavascriptInterface(blobBridge, BLOB_BRIDGE_NAME)

                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                            loadProgress = newProgress
                                        }

                                        override fun onReceivedTitle(view: WebView?, title: String?) {
                                            if (!title.isNullOrBlank()) pageTitle = title
                                        }
                                    }

                                    webViewClient = object : WebViewClient() {
                                        override fun shouldOverrideUrlLoading(
                                            view: WebView?,
                                            request: WebResourceRequest?,
                                        ): Boolean {
                                            val req = request ?: return false
                                            if (!req.isForMainFrame) return false
                                            val target = req.url?.toString().orEmpty()
                                            if (target.equals("about:blank", ignoreCase = true)) return false
                                            return when (val checked = WebImportUrl.validateUrl(target, serverBaseUrl)) {
                                                is ParsedImportUrl.Valid -> false
                                                is ParsedImportUrl.Rejected -> {
                                                    showBlocked(WebImportUrl.rejectionMessage(checked.reason))
                                                    true
                                                }
                                            }
                                        }

                                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                            if (!url.isNullOrBlank() && !url.equals("about:blank", ignoreCase = true)) {
                                                if (url != currentUrl && blobBridge.isActive()) {
                                                    blobBridge.cancel()
                                                    blobCaptureProgress = null
                                                }
                                                currentUrl = url
                                            }
                                            canGoBack = view?.canGoBack() == true
                                            canGoForward = view?.canGoForward() == true
                                            view?.evaluateJavascript(REVOKE_DELAY_JS, null)
                                        }

                                        override fun onPageFinished(view: WebView?, url: String?) {
                                            if (!url.isNullOrBlank() && !url.equals("about:blank", ignoreCase = true)) {
                                                currentUrl = url
                                            }
                                            canGoBack = view?.canGoBack() == true
                                            canGoForward = view?.canGoForward() == true
                                            view?.evaluateJavascript(REVOKE_DELAY_JS, null)
                                        }

                                        override fun doUpdateVisitedHistory(
                                            view: WebView?,
                                            url: String?,
                                            isReload: Boolean,
                                        ) {
                                            if (!url.isNullOrBlank() && !url.equals("about:blank", ignoreCase = true)) {
                                                currentUrl = url
                                            }
                                            canGoBack = view?.canGoBack() == true
                                            canGoForward = view?.canGoForward() == true
                                        }

                                        override fun onReceivedSslError(
                                            view: WebView?,
                                            handler: SslErrorHandler?,
                                            error: SslError?,
                                        ) {
                                            handler?.cancel()
                                            showBlocked("Blocked insecure TLS certificate.")
                                        }
                                    }

                                    setDownloadListener(
                                        DownloadListener { url, userAgent, contentDisposition, mimetype, contentLength ->
                                            val raw = url?.trim().orEmpty()
                                            val page = currentUrl.takeIf {
                                                WebImportUrl.validateUrl(it, serverBaseUrl) is ParsedImportUrl.Valid
                                            }
                                            if (raw.startsWith("blob:", ignoreCase = true)) {
                                                val inner = raw.substring(5)
                                                when (val checked = WebImportUrl.validateUrl(inner, serverBaseUrl)) {
                                                    is ParsedImportUrl.Rejected -> {
                                                        showBlocked(WebImportUrl.rejectionMessage(checked.reason))
                                                        return@DownloadListener
                                                    }
                                                    is ParsedImportUrl.Valid -> {
                                                        if (dataDecodeJob?.isActive == true || blobCaptureProgress != null) {
                                                            showBlocked("A download is already in progress.")
                                                            return@DownloadListener
                                                        }
                                                        val token = blobBridge.begin(
                                                            sourceUrl = checked.url,
                                                            pageUrl = page,
                                                            contentDisposition = contentDisposition,
                                                            mimeType = mimetype,
                                                        )
                                                        if (token == null) {
                                                            showBlocked("A download is already in progress.")
                                                            return@DownloadListener
                                                        }
                                                        blobCaptureProgress = 0L to -1L
                                                        val js = buildBlobReaderJs(
                                                            blobUrl = raw,
                                                            transferId = token.id,
                                                            secret = token.secret,
                                                            chunkSizeBytes = BLOB_CHUNK_BYTES,
                                                        )
                                                        evaluateJavascript(js, null)
                                                        return@DownloadListener
                                                    }
                                                }
                                            }
                                            if (raw.startsWith("data:", ignoreCase = true)) {
                                                if (blobBridge.isActive() || dataDecodeJob?.isActive == true || blobCaptureProgress != null) {
                                                    showBlocked("A download is already in progress.")
                                                    return@DownloadListener
                                                }
                                                blobCaptureProgress = 0L to -1L
                                                dataDecodeJob = scope.launch {
                                                    var pendingDataFile: File? = null
                                                    try {
                                                        val decoded = withContext(Dispatchers.IO) {
                                                            WebImportUrl.writeDataUrlToTempFile(raw, context.cacheDir).also {
                                                                pendingDataFile = it.file
                                                            }
                                                        }
                                                        if (disposed.get()) {
                                                            pendingDataFile?.delete()
                                                            pendingDataFile = null
                                                            return@launch
                                                        }
                                                        val resolvedMime = when {
                                                            !decoded.mimeType.equals("application/octet-stream", ignoreCase = true) -> decoded.mimeType
                                                            !mimetype.isNullOrBlank() -> mimetype
                                                            else -> decoded.mimeType
                                                        }
                                                        val filename = WebImportUrl.filenameFromUrlOrDisposition(
                                                            url = "",
                                                            contentDisposition = contentDisposition,
                                                            mimeType = resolvedMime,
                                                        )
                                                        blobCaptureProgress = null
                                                        pendingDataFile = null
                                                        currentOnCaptureState.value(
                                                            CapturedWebDownload(
                                                                downloadUrl = page.orEmpty(),
                                                                pageUrl = page,
                                                                filename = filename,
                                                                mimeType = resolvedMime.substringBefore(';').trim(),
                                                                contentLength = decoded.byteCount,
                                                                cookieHeader = null,
                                                                userAgent = null,
                                                                localFile = decoded.file,
                                                            ),
                                                        )
                                                    } catch (e: CancellationException) {
                                                        pendingDataFile?.delete()
                                                        throw e
                                                    } catch (e: PublicDownloadException) {
                                                        pendingDataFile?.delete()
                                                        showBlocked(e.message ?: "Could not capture download.")
                                                    } catch (e: Throwable) {
                                                        pendingDataFile?.delete()
                                                        showBlocked(e.message ?: "Could not capture download.")
                                                    } finally {
                                                        blobCaptureProgress = null
                                                        dataDecodeJob = null
                                                    }
                                                }
                                                return@DownloadListener
                                            }
                                            when (val checked = WebImportUrl.validateUrl(raw, serverBaseUrl)) {
                                                is ParsedImportUrl.Rejected -> {
                                                    showBlocked(WebImportUrl.rejectionMessage(checked.reason))
                                                }
                                                is ParsedImportUrl.Valid -> {
                                                    val cookie = runCatching { EdgeCookies.header(checked.url) }.getOrNull()
                                                    val filename = WebImportUrl.filenameFromUrlOrDisposition(
                                                        url = checked.url,
                                                        contentDisposition = contentDisposition,
                                                        mimeType = mimetype,
                                                    )
                                                    currentOnCaptureState.value(
                                                        CapturedWebDownload(
                                                            downloadUrl = checked.url,
                                                            pageUrl = page,
                                                            filename = filename,
                                                            mimeType = mimetype,
                                                            contentLength = contentLength,
                                                            cookieHeader = cookie,
                                                            userAgent = userAgent,
                                                        ),
                                                    )
                                                }
                                            }
                                        },
                                    )

                                    webViewRef = this
                                    loadUrl(initialUrl)
                                }
                            },
                            onRelease = { view ->
                                dataDecodeJob?.cancel()
                                dataDecodeJob = null
                                blobBridge.cancel()
                                blobCaptureProgress = null
                                if (webViewRef === view) webViewRef = null
                                destroyImportWebView(view)
                            },
                        )
                    }
                }

                val capture = blobCaptureProgress
                if (capture != null) {
                    val (written, total) = capture
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            tonalElevation = 6.dp,
                            modifier = Modifier
                                .padding(horizontal = 24.dp)
                                .widthIn(min = 240.dp, max = 360.dp)
                                .fillMaxWidth(),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(20.dp),
                            ) {
                                Text(
                                    text = if (total > 0L) {
                                        "Capturing download… ${WebImportUrl.formatBytes(written)} / ${WebImportUrl.formatBytes(total)}"
                                    } else {
                                        "Capturing download…"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                if (total > 0L) {
                                    LinearProgressIndicator(
                                        progress = { (written.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                                TextButton(
                                    onClick = {
                                        dataDecodeJob?.cancel()
                                        dataDecodeJob = null
                                        blobBridge.cancel()
                                        blobCaptureProgress = null
                                    },
                                    modifier = Modifier.align(Alignment.End),
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureImportWebSettings(settings: WebSettings) {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    settings.setSupportMultipleWindows(false)
    settings.builtInZoomControls = true
    settings.displayZoomControls = false
    settings.useWideViewPort = true
    settings.loadWithOverviewMode = true
}

private const val BLOB_BRIDGE_NAME = "__pbBlobBridge"
private const val BLOB_CHUNK_BYTES = 512 * 1024

// Delay immediate URL.revokeObjectURL calls briefly so DownloadListener's async fetch(blob:) can grab the Blob.
private const val REVOKE_DELAY_JS =
    "(function(){try{if(typeof URL==='undefined'||typeof URL.revokeObjectURL!=='function'||URL.revokeObjectURL.__pb)return;" +
        "var o=URL.revokeObjectURL.bind(URL);var w=function(u){setTimeout(function(){try{o(u);}catch(e){}},5000);};" +
        "w.__pb=true;URL.revokeObjectURL=w;}catch(e){}})();"

internal fun buildBlobReaderJs(
    blobUrl: String,
    transferId: String,
    secret: String,
    chunkSizeBytes: Int = BLOB_CHUNK_BYTES,
): String {
    val qUrl = JSONObject.quote(blobUrl)
    val qId = JSONObject.quote(transferId)
    val qSecret = JSONObject.quote(secret)
    return "(async function(){" +
        "var b=window.$BLOB_BRIDGE_NAME;if(!b)return;" +
        "var id=$qId,s=$qSecret,u=$qUrl,cs=$chunkSizeBytes;" +
        "try{" +
        "var r=await fetch(u);" +
        "if(!r.ok){b.onError(id,s,'Could not read download ('+r.status+').');return;}" +
        "var bl=await r.blob();" +
        "if(!bl||bl.size<=0){b.onError(id,s,'Downloaded file is empty.');return;}" +
        "if(!b.onStart(id,s,bl.size,bl.type||''))return;" +
        "var off=0;" +
        "while(off<bl.size){" +
        "var sl=bl.slice(off,off+cs);" +
        "var du=await new Promise(function(res,rej){" +
        "var fr=new FileReader();" +
        "fr.onload=function(){res(fr.result);};" +
        "fr.onerror=function(){rej(new Error('Failed to read download chunk.'));};" +
        "fr.readAsDataURL(sl);" +
        "});" +
        "var c=typeof du==='string'?du.indexOf(','):-1;" +
        "if(c<0){b.onError(id,s,'Malformed download chunk.');return;}" +
        "if(!b.onChunk(id,s,du.slice(c+1)))return;" +
        "off+=sl.size;" +
        "}" +
        "b.onComplete(id,s);" +
        "}catch(e){try{b.onError(id,s,(e&&e.message)?String(e.message):'Could not capture download.');}catch(_){}}" +
        "})();"
}

internal data class BlobTransferToken(val id: String, val secret: String)

internal data class CompletedBlobDownload(
    val file: File,
    val filename: String,
    val mimeType: String?,
    val byteCount: Long,
    val downloadUrl: String,
    val pageUrl: String?,
)

/**
 * Token-gated, single-transfer bridge streaming a user-triggered `blob:` download
 * from WebView directly into a temp file capped at [maxBytes] (no full-file RAM buffer).
 */
internal class BlobDownloadBridge(
    private val cacheDir: File,
    private val maxBytes: Long = PublicFileDownloader.DEFAULT_MAX_BYTES,
    private val dispatch: (() -> Unit) -> Unit,
    private val onProgress: (bytesWritten: Long, totalBytes: Long) -> Unit,
    private val onComplete: (CompletedBlobDownload) -> Unit,
    private val onError: (String) -> Unit,
) {
    private class ActiveTransfer(
        val id: String,
        val secretBytes: ByteArray,
        val sourceUrl: String,
        val pageUrl: String?,
        val contentDisposition: String?,
        val initialMimeType: String?,
        var blobMimeType: String? = null,
        var totalBytes: Long = -1L,
        var writtenBytes: Long = 0L,
        var lastReportedBytes: Long = 0L,
        var started: Boolean = false,
        var file: File? = null,
        var stream: FileOutputStream? = null,
    )

    private var active: ActiveTransfer? = null

    @Synchronized
    fun begin(
        sourceUrl: String,
        pageUrl: String?,
        contentDisposition: String?,
        mimeType: String?,
    ): BlobTransferToken? {
        if (active != null) return null
        val id = UUID.randomUUID().toString()
        val secret = UUID.randomUUID().toString()
        active = ActiveTransfer(
            id = id,
            secretBytes = secret.toByteArray(Charsets.UTF_8),
            sourceUrl = sourceUrl,
            pageUrl = pageUrl,
            contentDisposition = contentDisposition,
            initialMimeType = mimeType?.trim()?.takeIf { it.isNotEmpty() },
        )
        return BlobTransferToken(id = id, secret = secret)
    }

    @Synchronized
    fun isActive(): Boolean = active != null

    @Synchronized
    fun cancel() {
        val current = active ?: return
        active = null
        closeAndDelete(current)
    }

    @JavascriptInterface
    @Synchronized
    fun onStart(id: String?, secret: String?, totalBytes: Long, blobMime: String?): Boolean {
        val current = matchActive(id, secret) ?: return false
        if (current.started) {
            failActive("Duplicate download start.")
            return false
        }
        val cleanedMime = blobMime?.trim()?.takeIf { it.isNotEmpty() }
        if (WebImportUrl.isHtmlContentType(cleanedMime) ||
            (cleanedMime == null && WebImportUrl.isHtmlContentType(current.initialMimeType))
        ) {
            failActive("This link returned a webpage instead of a downloadable file.")
            return false
        }
        if (totalBytes <= 0L) {
            failActive("Downloaded file is empty.")
            return false
        }
        if (totalBytes > maxBytes) {
            failActive("File exceeds the ${WebImportUrl.formatBytes(maxBytes)} download limit.")
            return false
        }
        return try {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            val target = File.createTempFile("web-blob-", ".tmp", cacheDir)
            current.file = target
            current.stream = FileOutputStream(target)
            current.totalBytes = totalBytes
            current.blobMimeType = cleanedMime
            current.started = true
            dispatch { onProgress(0L, totalBytes) }
            true
        } catch (t: Throwable) {
            failActive(t.message?.takeIf { it.isNotBlank() } ?: "Could not save download.")
            false
        }
    }

    @JavascriptInterface
    @Synchronized
    fun onChunk(id: String?, secret: String?, base64Chunk: String?): Boolean {
        val current = matchActive(id, secret) ?: return false
        val out = current.stream
        if (!current.started || out == null) {
            failActive("Download chunk arrived before start.")
            return false
        }
        val decoded = base64Chunk?.decodeBase64()
        if (decoded == null) {
            failActive("Malformed in-browser download chunk.")
            return false
        }
        val nextWritten = current.writtenBytes + decoded.size
        if (nextWritten > maxBytes) {
            failActive("File exceeds the ${WebImportUrl.formatBytes(maxBytes)} download limit.")
            return false
        }
        return try {
            if (decoded.size > 0) {
                decoded.write(out)
            }
            current.writtenBytes = nextWritten
            if (nextWritten - current.lastReportedBytes >= PROGRESS_STEP_BYTES || nextWritten == current.totalBytes) {
                current.lastReportedBytes = nextWritten
                val total = current.totalBytes
                dispatch { onProgress(nextWritten, total) }
            }
            true
        } catch (t: Throwable) {
            failActive(t.message?.takeIf { it.isNotBlank() } ?: "Failed writing download.")
            false
        }
    }

    @JavascriptInterface
    @Synchronized
    fun onComplete(id: String?, secret: String?) {
        val current = matchActive(id, secret) ?: return
        active = null
        val file = current.file
        val out = current.stream
        current.stream = null
        try {
            out?.flush()
            out?.close()
        } catch (t: Throwable) {
            file?.delete()
            val msg = t.message?.takeIf { it.isNotBlank() } ?: "Failed finalizing download."
            dispatch { onError(msg) }
            return
        }
        if (!current.started || file == null || current.writtenBytes <= 0L) {
            file?.delete()
            dispatch { onError("Downloaded file is empty.") }
            return
        }
        val resolvedMime = when {
            current.blobMimeType != null &&
                !current.blobMimeType.equals("application/octet-stream", ignoreCase = true) -> current.blobMimeType
            current.initialMimeType != null -> current.initialMimeType
            else -> current.blobMimeType
        }
        val filename = WebImportUrl.filenameFromUrlOrDisposition(
            url = "",
            contentDisposition = current.contentDisposition,
            mimeType = resolvedMime,
        )
        val completed = CompletedBlobDownload(
            file = file,
            filename = filename,
            mimeType = resolvedMime?.substringBefore(';')?.trim(),
            byteCount = current.writtenBytes,
            downloadUrl = current.pageUrl ?: current.sourceUrl,
            pageUrl = current.pageUrl,
        )
        dispatch { onComplete(completed) }
    }

    @JavascriptInterface
    @Synchronized
    fun onError(id: String?, secret: String?, message: String?) {
        matchActive(id, secret) ?: return
        val cleaned = message?.trim()?.takeIf { it.isNotEmpty() }?.take(240)
            ?: "Could not capture in-browser download."
        failActive(cleaned)
    }

    private fun matchActive(id: String?, secret: String?): ActiveTransfer? {
        val current = active ?: return null
        if (id != current.id || secret == null) return null
        val supplied = secret.toByteArray(Charsets.UTF_8)
        return if (MessageDigest.isEqual(supplied, current.secretBytes)) current else null
    }

    private fun failActive(message: String) {
        val current = active ?: return
        active = null
        closeAndDelete(current)
        dispatch { onError(message) }
    }

    private fun closeAndDelete(transfer: ActiveTransfer) {
        runCatching { transfer.stream?.close() }
        transfer.stream = null
        transfer.file?.delete()
        transfer.file = null
    }

    companion object {
        private const val PROGRESS_STEP_BYTES = 64L * 1024L
    }
}

private fun destroyImportWebView(webView: WebView) {
    runCatching {
        webView.setDownloadListener(null)
        webView.removeJavascriptInterface(BLOB_BRIDGE_NAME)
        webView.stopLoading()
        webView.loadUrl("about:blank")
        webView.onPause()
        webView.removeAllViews()
        webView.destroy()
    }
}
