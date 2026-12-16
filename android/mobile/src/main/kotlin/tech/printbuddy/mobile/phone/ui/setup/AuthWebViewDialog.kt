package tech.printbuddy.mobile.phone.ui.setup

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.phone.bg.EdgeCookies
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.repo.AuthRepository
import tech.printbuddy.mobile.phone.data.repo.OidcRedirectResult
import tech.printbuddy.mobile.phone.data.store.EdgeAccessConfig
import tech.printbuddy.mobile.phone.data.store.ServerProfile
import tech.printbuddy.mobile.phone.ui.common.ErrorState
import tech.printbuddy.mobile.phone.ui.common.LoadingState

/**
 * Full-screen embedded WebView dialog running an OIDC provider's authorization
 * flow. Every main-frame navigation is validated through
 * [AuthRepository.validateOidcRedirect] so `/login#oidc_token=...` is
 * intercepted before the SPA can consume it and unsafe schemes or HTTPS
 * downgrades are blocked immediately.
 */
@Composable
fun OidcWebViewDialog(
    providerName: String,
    authorizeUrl: String,
    probedBaseUrl: String,
    authRepo: AuthRepository,
    edgeSession: EdgeAccessConfig.BrowserSession? = null,
    onToken: (String) -> Unit,
    onError: (String) -> Unit,
    onBlocked: () -> Unit,
    onDismiss: () -> Unit,
) {
    val currentOnToken by rememberUpdatedState(onToken)
    val currentOnError by rememberUpdatedState(onError)
    val currentOnBlocked by rememberUpdatedState(onBlocked)
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    val requiresHttps = remember(probedBaseUrl) {
        ServerProfile.normalizeBaseUrl(probedBaseUrl).startsWith("https://", ignoreCase = true)
    }
    val initialOutcome = remember(authorizeUrl, probedBaseUrl, requiresHttps) {
        val trimmed = authorizeUrl.trim()
        if (trimmed.isEmpty() || trimmed.equals("about:blank", ignoreCase = true)) {
            OidcRedirectResult.Blocked
        } else {
            val result = authRepo.validateOidcRedirect(probedBaseUrl, trimmed)
            if (result == OidcRedirectResult.Ignore &&
                isDisallowedNavigation(trimmed, requiresHttps)
            ) {
                OidcRedirectResult.Blocked
            } else {
                result
            }
        }
    }

    var attempt by remember { mutableIntStateOf(0) }
    var cookiesReady by remember(attempt, authorizeUrl) { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var sslFailed by remember { mutableStateOf(false) }
    val handled = remember(attempt, authorizeUrl) { AtomicBoolean(false) }

    fun handleDismiss() {
        EdgeCookies.clear()
        currentOnDismiss()
    }

    DisposableEffect(Unit) {
        onDispose { EdgeCookies.clear() }
    }

    LaunchedEffect(initialOutcome, authorizeUrl) {
        when (initialOutcome) {
            OidcRedirectResult.Ignore -> Unit
            OidcRedirectResult.Blocked -> if (handled.compareAndSet(false, true)) {
                EdgeCookies.clear()
                currentOnBlocked()
            }
            is OidcRedirectResult.Error -> if (handled.compareAndSet(false, true)) {
                EdgeCookies.clear()
                currentOnError(initialOutcome.message)
            }
            is OidcRedirectResult.Token -> if (handled.compareAndSet(false, true)) {
                EdgeCookies.clear()
                currentOnToken(initialOutcome.token)
            }
        }
    }

    LaunchedEffect(attempt, authorizeUrl, initialOutcome) {
        if (initialOutcome == OidcRedirectResult.Ignore) {
            clearWebViewCookies()
            cookiesReady = true
        }
    }

    Dialog(
        onDismissRequest = ::handleDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = "Sign in with $providerName",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = ::handleDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_close),
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when {
                    initialOutcome != OidcRedirectResult.Ignore || !cookiesReady -> {
                        LoadingState(message = "Preparing sign-in…")
                    }
                    loadFailed -> {
                        ErrorState(
                            message = if (sslFailed) {
                                "TLS certificate validation failed. The embedded browser only trusts system certificates."
                            } else {
                                "Could not load the sign-in page. Check your connection and try again."
                            },
                            onRetry = {
                                loadFailed = false
                                sslFailed = false
                                isLoading = true
                                attempt++
                            },
                        )
                    }
                    else -> {
                        key(attempt) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                        )
                                        configureAuthWebSettings(settings)
                                        CookieManager.getInstance().setAcceptCookie(true)
                                        seedEdgeCookieIfApplicable(edgeSession, probedBaseUrl)

                                        fun intercept(url: String?, view: WebView?): Boolean {
                                            if (url.isNullOrBlank()) return false
                                            val result = authRepo.validateOidcRedirect(
                                                probedBaseUrl = probedBaseUrl,
                                                candidateUrl = url,
                                            )
                                            if (result == OidcRedirectResult.Ignore &&
                                                isDisallowedNavigation(url, requiresHttps)
                                            ) {
                                                view?.stopLoading()
                                                if (handled.compareAndSet(false, true)) {
                                                    EdgeCookies.clear()
                                                    currentOnBlocked()
                                                }
                                                return true
                                            }
                                            return when (result) {
                                                OidcRedirectResult.Ignore -> false
                                                is OidcRedirectResult.Token -> {
                                                    view?.stopLoading()
                                                    if (handled.compareAndSet(false, true)) {
                                                        EdgeCookies.clear()
                                                        currentOnToken(result.token)
                                                    }
                                                    true
                                                }
                                                is OidcRedirectResult.Error -> {
                                                    view?.stopLoading()
                                                    if (handled.compareAndSet(false, true)) {
                                                        EdgeCookies.clear()
                                                        currentOnError(result.message)
                                                    }
                                                    true
                                                }
                                                OidcRedirectResult.Blocked -> {
                                                    view?.stopLoading()
                                                    if (handled.compareAndSet(false, true)) {
                                                        EdgeCookies.clear()
                                                        currentOnBlocked()
                                                    }
                                                    true
                                                }
                                            }
                                        }

                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                            ): Boolean {
                                                val req = request ?: return false
                                                if (!req.isForMainFrame) return false
                                                return intercept(req.url.toString(), view)
                                            }

                                            override fun onPageStarted(
                                                view: WebView?,
                                                url: String?,
                                                favicon: Bitmap?,
                                            ) {
                                                if (intercept(url, view)) return
                                                isLoading = true
                                            }

                                            override fun doUpdateVisitedHistory(
                                                view: WebView?,
                                                url: String?,
                                                isReload: Boolean,
                                            ) {
                                                intercept(url, view)
                                            }

                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                if (intercept(url, view)) return
                                                isLoading = false
                                            }

                                            override fun onReceivedError(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                                error: WebResourceError?,
                                            ) {
                                                if (request?.isForMainFrame == true && !handled.get()) {
                                                    isLoading = false
                                                    loadFailed = true
                                                }
                                            }

                                            override fun onReceivedSslError(
                                                view: WebView?,
                                                handler: SslErrorHandler?,
                                                error: SslError?,
                                            ) {
                                                handler?.cancel()
                                                if (!handled.get()) {
                                                    isLoading = false
                                                    sslFailed = true
                                                    loadFailed = true
                                                }
                                            }
                                        }

                                        if (!intercept(authorizeUrl, this)) {
                                            loadUrl(authorizeUrl)
                                        }
                                    }
                                },
                                onRelease = { webView ->
                                    destroyWebViewSafely(webView)
                                    EdgeCookies.clear()
                                },
                            )
                        }
                        if (isLoading) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full-screen embedded WebView dialog for Cloudflare Access browser sign-in.
 * When [clearCookiesFirst] is `true`, existing WebView cookies are cleared and
 * flushed before loading so a stale/rejected `CF_Authorization` cookie cannot
 * be re-read as a fresh session.
 */
@Composable
fun EdgeAccessWebViewDialog(
    host: String,
    httpsPort: Int? = null,
    clearCookiesFirst: Boolean = true,
    onSuccess: (EdgeAccessConfig.BrowserSession) -> Unit,
    onDismiss: () -> Unit,
) {
    val cleanHost = remember(host) { host.trim().lowercase(Locale.US) }
    val targetUrl = remember(cleanHost, httpsPort) { buildHttpsOrigin(cleanHost, httpsPort) }
    val targetRequiresHttps = remember(targetUrl) {
        targetUrl.startsWith("https://", ignoreCase = true)
    }
    val currentOnSuccess by rememberUpdatedState(onSuccess)
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    var attempt by remember { mutableIntStateOf(0) }
    var cookiesReady by remember(cleanHost, httpsPort, attempt, clearCookiesFirst) {
        mutableStateOf(!clearCookiesFirst)
    }
    var isLoading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var sslFailed by remember { mutableStateOf(false) }
    val handled = remember(cleanHost, httpsPort, attempt) { AtomicBoolean(false) }

    fun handleDismiss() {
        EdgeCookies.clear()
        currentOnDismiss()
    }

    DisposableEffect(Unit) {
        onDispose { EdgeCookies.clear() }
    }

    LaunchedEffect(cleanHost, httpsPort, attempt, clearCookiesFirst) {
        if (clearCookiesFirst) {
            clearWebViewCookies()
            cookiesReady = true
        }
    }

    Dialog(
        onDismissRequest = ::handleDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
        ),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Cloudflare Access",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = cleanHost,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = ::handleDismiss) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_close),
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when {
                    !cookiesReady -> LoadingState(message = "Preparing sign-in…")
                    loadFailed -> ErrorState(
                        message = if (sslFailed) {
                            "TLS certificate validation failed for $cleanHost."
                        } else {
                            "Could not load Cloudflare Access sign-in. Check your connection and try again."
                        },
                        onRetry = {
                            loadFailed = false
                            sslFailed = false
                            isLoading = true
                            attempt++
                        },
                    )
                    else -> {
                        key(attempt) {
                            AndroidView(
                                modifier = Modifier.fillMaxSize(),
                                factory = { ctx ->
                                    WebView(ctx).apply {
                                        layoutParams = ViewGroup.LayoutParams(
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                            ViewGroup.LayoutParams.MATCH_PARENT,
                                        )
                                        configureAuthWebSettings(settings)
                                        CookieManager.getInstance().setAcceptCookie(true)

                                        fun checkCookie(): Boolean {
                                            if (handled.get()) return true
                                            val header = EdgeCookies.header(targetUrl) ?: return false
                                            val rawCookie = extractCookieValue(
                                                cookieHeader = header,
                                                name = EdgeAccessConfig.BrowserSession.COOKIE_NAME,
                                            ) ?: return false
                                            val session = EdgeAccessConfig.BrowserSession.fromCookie(
                                                host = cleanHost,
                                                cookie = rawCookie,
                                            ) ?: return false
                                            if (session.isExpired()) return false
                                            if (handled.compareAndSet(false, true)) {
                                                EdgeCookies.clear()
                                                currentOnSuccess(session)
                                                return true
                                            }
                                            return false
                                        }

                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                            ): Boolean {
                                                val req = request ?: return false
                                                if (!req.isForMainFrame) return false
                                                return isDisallowedNavigation(
                                                    candidateUrl = req.url.toString(),
                                                    requiresHttps = targetRequiresHttps,
                                                )
                                            }

                                            override fun onPageStarted(
                                                view: WebView?,
                                                url: String?,
                                                favicon: Bitmap?,
                                            ) {
                                                if (url != null &&
                                                    isDisallowedNavigation(url, targetRequiresHttps)
                                                ) {
                                                    view?.stopLoading()
                                                    if (!handled.get()) {
                                                        isLoading = false
                                                        loadFailed = true
                                                    }
                                                    return
                                                }
                                                if (checkCookie()) return
                                                isLoading = true
                                            }

                                            override fun doUpdateVisitedHistory(
                                                view: WebView?,
                                                url: String?,
                                                isReload: Boolean,
                                            ) {
                                                checkCookie()
                                            }

                                            override fun onPageFinished(view: WebView?, url: String?) {
                                                if (checkCookie()) return
                                                isLoading = false
                                            }

                                            override fun onReceivedError(
                                                view: WebView?,
                                                request: WebResourceRequest?,
                                                error: WebResourceError?,
                                            ) {
                                                if (request?.isForMainFrame == true && !handled.get()) {
                                                    isLoading = false
                                                    loadFailed = true
                                                }
                                            }

                                            override fun onReceivedSslError(
                                                view: WebView?,
                                                handler: SslErrorHandler?,
                                                error: SslError?,
                                            ) {
                                                handler?.cancel()
                                                if (!handled.get()) {
                                                    isLoading = false
                                                    sslFailed = true
                                                    loadFailed = true
                                                }
                                            }
                                        }

                                        if (cleanHost.isEmpty() ||
                                            isDisallowedNavigation(targetUrl, targetRequiresHttps)
                                        ) {
                                            isLoading = false
                                            loadFailed = true
                                        } else {
                                            loadUrl(targetUrl)
                                        }
                                    }
                                },
                                onRelease = { webView ->
                                    destroyWebViewSafely(webView)
                                    EdgeCookies.clear()
                                },
                            )
                        }
                        if (isLoading) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dialog for entering a Cloudflare Access service token (Client ID + write-only
 * Client Secret) bound strictly to HTTPS requests for [host].
 */
@Composable
internal fun EdgeServiceTokenDialog(
    host: String,
    initialClientId: String = "",
    onSave: (EdgeAccessConfig.ServiceToken) -> Unit,
    onDismiss: () -> Unit,
    onSwitchToBrowser: (() -> Unit)? = null,
) {
    val cleanHost = remember(host) { host.trim().lowercase(Locale.US) }
    var clientId by remember { mutableStateOf(initialClientId) }
    var clientSecret by remember { mutableStateOf("") }
    var showSecret by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Service token") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Scoped strictly to https://$cleanHost.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                )
                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    label = { Text(text = "CF-Access-Client-Id") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Next,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = clientSecret,
                    onValueChange = { clientSecret = it },
                    label = { Text(text = "CF-Access-Client-Secret") },
                    singleLine = true,
                    visualTransformation = if (showSecret) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showSecret = !showSecret }) {
                            Icon(
                                imageVector = if (showSecret) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = if (showSecret) "Hide secret" else "Show secret",
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                        autoCorrectEnabled = false,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (onSwitchToBrowser != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    TextButton(
                        onClick = onSwitchToBrowser,
                        modifier = Modifier.align(Alignment.Start),
                    ) {
                        Text(text = "Use browser sign-in instead")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = clientId.isNotBlank() && clientSecret.isNotBlank(),
                onClick = {
                    val token = EdgeAccessConfig.ServiceToken(
                        host = cleanHost,
                        clientId = clientId.trim(),
                        clientSecret = clientSecret.trim(),
                    )
                    clientSecret = ""
                    onSave(token)
                },
            ) {
                Text(text = stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureAuthWebSettings(settings: WebSettings) {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.allowFileAccess = false
    settings.allowContentAccess = false
    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
    settings.setSupportMultipleWindows(false)
}

private fun seedEdgeCookieIfApplicable(
    edgeSession: EdgeAccessConfig.BrowserSession?,
    probedBaseUrl: String,
) {
    if (edgeSession == null || edgeSession.isExpired()) return
    if (!edgeSession.appliesTo(probedBaseUrl)) return
    val parsed = ServerProfile.normalizeBaseUrl(probedBaseUrl).toHttpUrlOrNull() ?: return
    val origin = buildHttpsOrigin(parsed.host, parsed.port.takeIf { it != 443 })
    val cookie = "${EdgeAccessConfig.BrowserSession.COOKIE_NAME}=${edgeSession.cookie}; Secure; HttpOnly; Path=/"
    runCatching {
        CookieManager.getInstance().setCookie(origin, cookie)
    }
}

private suspend fun clearWebViewCookies() {
    suspendCancellableCoroutine<Unit> { cont ->
        EdgeCookies.clear {
            if (cont.isActive) cont.resume(Unit)
        }
    }
}

private fun isDisallowedNavigation(candidateUrl: String, requiresHttps: Boolean): Boolean {
    val trimmed = candidateUrl.trim()
    if (trimmed.isEmpty()) return true
    if (trimmed.equals("about:blank", ignoreCase = true)) return false
    val parsed = trimmed.toHttpUrlOrNull() ?: return true
    return requiresHttps && !parsed.isHttps
}

private fun destroyWebViewSafely(webView: WebView) {
    runCatching {
        webView.stopLoading()
        webView.loadUrl("about:blank")
        webView.onPause()
        webView.removeAllViews()
        webView.destroy()
    }
}

internal fun buildHttpsOrigin(host: String, httpsPort: Int?): String {
    val cleanHost = host.trim().lowercase(Locale.US)
    val hostPart = if (cleanHost.contains(':') && !cleanHost.startsWith('[')) {
        "[$cleanHost]"
    } else {
        cleanHost
    }
    return if (httpsPort != null && httpsPort > 0 && httpsPort != 443) {
        "https://$hostPart:$httpsPort/"
    } else {
        "https://$hostPart/"
    }
}

internal fun extractCookieValue(cookieHeader: String, name: String): String? {
    val prefix = "$name="
    for (part in cookieHeader.split(';')) {
        val trimmed = part.trim()
        if (!trimmed.startsWith(prefix)) continue
        val value = trimmed.substring(prefix.length).trim()
        if (value.isNotEmpty()) return value
    }
    return null
}

internal fun isSameServerOriginOrUpgrade(initialUrl: String, currentUrl: String): Boolean {
    val initial = ServerProfile.normalizeBaseUrl(initialUrl).toHttpUrlOrNull() ?: return false
    val current = ServerProfile.normalizeBaseUrl(currentUrl).toHttpUrlOrNull() ?: return false
    if (!initial.host.equals(current.host, ignoreCase = true)) return false
    if (initial.scheme.equals(current.scheme, ignoreCase = true)) {
        return initial.port == current.port
    }
    // Preserve CA/cert when upgrading the same host from default HTTP (80) to HTTPS (443).
    return !initial.isHttps && initial.port == 80 && current.isHttps && current.port == 443
}

internal fun httpsHostAndPortOf(rawUrl: String): Pair<String, Int?>? {
    val normalized = ServerProfile.normalizeBaseUrl(rawUrl)
    val parsed = normalized.toHttpUrlOrNull() ?: return null
    if (!parsed.isHttps || parsed.host.isEmpty()) return null
    return parsed.host.lowercase(Locale.US) to parsed.port.takeIf { it != 443 }
}

internal fun upgradeUrlToHttps(rawUrl: String, host: String, httpsPort: Int?): String {
    val normalized = ServerProfile.normalizeBaseUrl(rawUrl)
    val parsed = normalized.toHttpUrlOrNull() ?: return buildHttpsOrigin(host, httpsPort).trimEnd('/')
    if (!parsed.host.equals(host, ignoreCase = true)) return normalized
    if (parsed.isHttps) return normalized
    val rebuilt = parsed.newBuilder()
        .scheme("https")
        .port(httpsPort?.takeIf { it in 1..65535 } ?: 443)
        .build()
        .toString()
        .trimEnd('/')
    return rebuilt
}

internal fun formatApiError(error: Throwable): String {
    val api = error as? ApiException ?: run {
        val hint = error.javaClass.simpleName.takeIf { it.length > 2 }
        return if (hint != null) {
            "Unexpected error ($hint). Please try again."
        } else {
            "Unexpected error. Please try again."
        }
    }
    return when (api.code) {
        ApiErrorCode.BAD_CERTIFICATE -> api.detail
            ?: "Server certificate is not trusted. Add a custom CA in TLS & Cloudflare Access."
        ApiErrorCode.CLIENT_CERT_REFUSED -> api.detail
            ?: "The server rejected the client certificate. Check your PKCS#12 file and passphrase."
        ApiErrorCode.EDGE_ACCESS_REQUIRED ->
            "Cloudflare Access sign-in is required to reach this server."
        ApiErrorCode.EDGE_ACCESS_REJECTED ->
            "Cloudflare Access rejected the saved session or service token."
        ApiErrorCode.NOT_PRINTBUDDY ->
            "That address does not appear to be a Printbuddy server."
        ApiErrorCode.UNAUTHORIZED -> api.detail ?: "Invalid credentials or session expired."
        ApiErrorCode.FORBIDDEN -> api.detail ?: "Access denied."
        ApiErrorCode.TOO_MANY_ATTEMPTS -> api.detail
            ?: "Too many attempts. Please wait and try again."
        ApiErrorCode.NOT_FOUND,
        ApiErrorCode.ROUTE_ABSENT,
        -> api.detail ?: "Endpoint not found on this server."
        ApiErrorCode.CONFLICT -> api.detail ?: "Request conflicted with the current server state."
        ApiErrorCode.BAD_REQUEST -> api.detail ?: "Invalid request."
        ApiErrorCode.NETWORK -> api.detail
            ?: "Could not reach the server. Check the address and network connection."
        ApiErrorCode.BAD_RESPONSE,
        ApiErrorCode.MALFORMED_RESPONSE,
        -> api.detail ?: "Unexpected response from the server."
        ApiErrorCode.CANCELLED -> "Request cancelled."
    }
}
