package tech.printbuddy.mobile.phone.ui.setup

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.toByteString
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.phone.PrintbuddyContainer
import tech.printbuddy.mobile.phone.bg.EdgeCookies
import tech.printbuddy.mobile.phone.data.model.LoginResult
import tech.printbuddy.mobile.phone.data.model.ServerFlavor
import tech.printbuddy.mobile.phone.data.model.TwoFactorMethod
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.ClientCert
import tech.printbuddy.mobile.phone.data.net.CustomCa
import tech.printbuddy.mobile.phone.data.net.DateTimeUtils
import tech.printbuddy.mobile.phone.data.net.PairingParseResult
import tech.printbuddy.mobile.phone.data.net.PairingPayload
import tech.printbuddy.mobile.phone.data.net.PairingPayloadParser
import tech.printbuddy.mobile.phone.data.net.PairingSource
import tech.printbuddy.mobile.phone.data.net.TlsFactory
import tech.printbuddy.mobile.phone.data.repo.ServerProbeResult
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.ClientCertConfig
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.CustomCaConfig
import tech.printbuddy.mobile.phone.data.store.EdgeAccessConfig
import tech.printbuddy.mobile.phone.data.store.ServerProfile
import tech.printbuddy.mobile.phone.data.store.StoredCredentials
import tech.printbuddy.mobile.phone.ui.common.PrintbuddyAppLogo

private enum class AuthTab { PASSWORD, API_KEY }

private data class EdgeSignInTarget(
    val host: String,
    val httpsPort: Int?,
    val retryProbeOnSuccess: Boolean,
)

private data class OidcRequest(
    val providerName: String,
    val authorizeUrl: String,
    val probedBaseUrl: String,
)

private data class PendingClientCertFile(
    val name: String,
    val dataBase64: String,
) {
    override fun toString(): String =
        "PendingClientCertFile(name=$name, hasData=${dataBase64.isNotEmpty()})"
}

/**
 * First-run and re-authentication screen for configuring the single Printbuddy
 * server, optional strict-TLS / Cloudflare Access credentials, and signing in
 * via OIDC/SSO, password (+ 2FA), API key, or no-auth mode.
 */
@Composable
fun SetupScreen(
    container: PrintbuddyContainer,
    initialProfile: ServerProfile?,
    needsReauth: Boolean,
    pendingPairingPrefill: PairingPayload? = null,
    onConsumePairingPrefill: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialBaseUrl = initialProfile?.baseUrl.orEmpty()

    var urlInput by rememberSaveable { mutableStateOf(initialBaseUrl) }
    val initialCreds = remember(initialBaseUrl) {
        if (initialBaseUrl.isNotBlank()) {
            container.store.loadCredentials(initialBaseUrl)
        } else {
            StoredCredentials()
        }
    }
    val needsCertReimport = remember { container.store.needsClientCertReimport() }
    val needsEdgeReimport = remember { container.store.needsEdgeAccessReimport() }

    var customCa by remember { mutableStateOf(initialCreds.ca) }
    var clientCert by remember { mutableStateOf(initialCreds.clientCert) }
    var edgeAccess by remember { mutableStateOf(initialCreds.edge) }
    var caModified by remember { mutableStateOf(false) }
    var certModified by remember { mutableStateOf(false) }
    var edgeModified by remember { mutableStateOf(false) }
    var lastEdgeTarget by remember { mutableStateOf<Pair<String, Int?>?>(null) }

    var tlsExpanded by rememberSaveable {
        mutableStateOf(
            initialCreds.ca != null ||
                initialCreds.clientCert != null ||
                initialCreds.edge != null ||
                needsCertReimport ||
                needsEdgeReimport,
        )
    }
    var tlsError by remember { mutableStateOf<String?>(null) }
    var showPasteCaDialog by remember { mutableStateOf(false) }
    var pendingCertFile by remember { mutableStateOf<PendingClientCertFile?>(null) }
    var edgeWebViewTarget by remember { mutableStateOf<EdgeSignInTarget?>(null) }
    var showServiceTokenDialog by remember { mutableStateOf(false) }

    var isProbing by remember { mutableStateOf(false) }
    var probeGeneration by remember { mutableIntStateOf(0) }
    var probeResult by remember { mutableStateOf<ServerProbeResult?>(null) }
    var probeError by remember { mutableStateOf<String?>(null) }
    var probeNeedsEdgeSignIn by remember { mutableStateOf<EdgeSignInTarget?>(null) }

    var authTab by rememberSaveable {
        mutableStateOf(
            if (initialProfile?.authMode == AuthMode.API_KEY) AuthTab.API_KEY else AuthTab.PASSWORD,
        )
    }
    var username by rememberSaveable { mutableStateOf("") }
    // Secrets and 2FA challenges stay strictly in local Compose memory (never rememberSaveable).
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var rememberMe by rememberSaveable { mutableStateOf(true) }
    var apiKey by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }

    var isSigningIn by remember { mutableStateOf(false) }
    var isScanningQr by remember { mutableStateOf(false) }
    var pendingQrPairing by remember { mutableStateOf<PairingPayload?>(null) }
    var authError by remember { mutableStateOf<String?>(null) }
    var activeOidc by remember { mutableStateOf<OidcRequest?>(null) }

    var pending2fa by remember { mutableStateOf<LoginResult.Requires2fa?>(null) }
    var selected2faMethod by remember { mutableStateOf(TwoFactorMethod.TOTP) }
    var twoFaCode by remember { mutableStateOf("") }
    var isResending2fa by remember { mutableStateOf(false) }
    var twoFaInfo by remember { mutableStateOf<String?>(null) }

    fun isDifferentOrigin(url: String): Boolean =
        initialBaseUrl.isNotBlank() && !isSameServerOriginOrUpgrade(initialBaseUrl, url)

    fun caFor(url: String): CustomCaConfig? =
        if (caModified || !isDifferentOrigin(url)) customCa else null

    fun certFor(url: String): ClientCertConfig? =
        if (certModified || !isDifferentOrigin(url)) clientCert else null

    fun edgeFor(url: String, override: EdgeAccessConfig? = null): EdgeAccessConfig? {
        val candidate = override ?: if (edgeModified || !isDifferentOrigin(url)) edgeAccess else null
        return candidate?.takeIf { it.appliesTo(url) }
    }

    fun runProbe(
        rawUrl: String = urlInput,
        edgeOverride: EdgeAccessConfig? = null,
    ) {
        val normalized = ServerProfile.normalizeBaseUrl(rawUrl)
        if (normalized.isEmpty()) {
            probeError = "Enter a server address."
            return
        }
        val gen = ++probeGeneration
        isProbing = true
        probeError = null
        probeNeedsEdgeSignIn = null
        authError = null
        pending2fa = null
        twoFaCode = ""
        twoFaInfo = null

        scope.launch {
            try {
                val result = container.authRepo.probeServer(
                    baseUrl = normalized,
                    ca = caFor(normalized),
                    clientCert = certFor(normalized),
                    edge = edgeFor(normalized, edgeOverride),
                )
                if (gen != probeGeneration) return@launch
                urlInput = result.baseUrl
                probeResult = result
                probeError = null
                probeNeedsEdgeSignIn = null
                httpsHostAndPortOf(result.baseUrl)?.let { lastEdgeTarget = it }
                if (initialProfile?.authMode == AuthMode.API_KEY && result.authEnabled) {
                    authTab = AuthTab.API_KEY
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (gen != probeGeneration) return@launch
                probeResult = null
                probeError = formatApiError(e)
                when (e.code) {
                    ApiErrorCode.BAD_CERTIFICATE,
                    ApiErrorCode.CLIENT_CERT_REFUSED,
                    -> tlsExpanded = true
                    ApiErrorCode.EDGE_ACCESS_REQUIRED,
                    ApiErrorCode.EDGE_ACCESS_REJECTED,
                    -> {
                        tlsExpanded = true
                        val host = e.edgeHost
                            ?: httpsHostAndPortOf(normalized)?.first
                        if (!host.isNullOrBlank()) {
                            val port = e.edgeHttpsPort?.takeIf { it != 443 }
                            lastEdgeTarget = host to port
                            val target = EdgeSignInTarget(
                                host = host,
                                httpsPort = port,
                                retryProbeOnSuccess = true,
                            )
                            probeNeedsEdgeSignIn = target
                            if (e.code == ApiErrorCode.EDGE_ACCESS_REQUIRED) {
                                edgeWebViewTarget = target
                            }
                        }
                    }
                    else -> Unit
                }
            } catch (e: Throwable) {
                if (gen != probeGeneration) return@launch
                probeResult = null
                val hint = e.javaClass.simpleName.takeIf { it.length > 2 }
                probeError = if (hint != null) {
                    "Unexpected error while connecting ($hint)."
                } else {
                    "Unexpected error while connecting."
                }
            } finally {
                if (gen == probeGeneration) isProbing = false
            }
        }
    }

    fun resetProbeState() {
        probeGeneration++
        isProbing = false
        probeResult = null
        probeError = null
        probeNeedsEdgeSignIn = null
        lastEdgeTarget = null
        authError = null
        pending2fa = null
        twoFaCode = ""
        twoFaInfo = null
    }

    LaunchedEffect(Unit) {
        if (needsReauth && initialBaseUrl.isNotBlank() && !needsCertReimport && !needsEdgeReimport) {
            runProbe(initialBaseUrl)
        }
    }

    LaunchedEffect(pendingPairingPrefill) {
        val prefill = pendingPairingPrefill ?: return@LaunchedEffect
        urlInput = prefill.serverUrl
        if (!prefill.apiKey.isNullOrBlank()) {
            apiKey = prefill.apiKey
            authTab = AuthTab.API_KEY
        }
        tlsExpanded = true
        resetProbeState()
        onConsumePairingPrefill()
    }

    suspend fun completeSignIn(
        baseUrl: String,
        authMode: AuthMode,
        jwt: String? = null,
        savedUsername: String? = null,
        savedPassword: String? = null,
        savedApiKey: String? = null,
        currentUser: CurrentUser? = null,
    ) {
        val normalizedBase = ServerProfile.normalizeBaseUrl(baseUrl).ifEmpty { baseUrl.trimEnd('/') }
        val profile = ServerProfile(
            baseUrl = normalizedBase,
            authMode = authMode,
            label = initialProfile?.takeIf { it.baseUrl == normalizedBase }?.label,
        )
        val differentOrigin = isDifferentOrigin(normalizedBase)
        val caToSave = caFor(normalizedBase)
        val certToSave = certFor(normalizedBase)
        val activeEdge = edgeFor(normalizedBase)
        withContext(Dispatchers.IO) {
            container.store.saveConfig(
                profile = profile,
                apiKey = savedApiKey,
                jwt = jwt,
                username = savedUsername,
                password = savedPassword,
                ca = caToSave,
                clientCert = certToSave,
                edge = activeEdge,
                updateCa = caModified || differentOrigin,
                updateClientCert = certModified || differentOrigin,
                updateEdge = edgeModified || differentOrigin,
            )
            if (authMode == AuthMode.JWT &&
                (savedUsername.isNullOrEmpty() || savedPassword == null)
            ) {
                container.store.clearRememberedLogin()
            }
        }
        if (differentOrigin && activeEdge == null) {
            EdgeCookies.clear()
        }
        password = ""
        apiKey = ""
        pending2fa = null
        twoFaCode = ""
        twoFaInfo = null
        container.activateServer(
            profile = profile,
            currentUser = currentUser,
            serverInfo = probeResult?.serverInfo,
        )
    }

    fun start2fa(challenge: LoginResult.Requires2fa) {
        pending2fa = challenge
        selected2faMethod = challenge.methods.firstOrNull() ?: TwoFactorMethod.TOTP
        twoFaCode = ""
        twoFaInfo = null
        authError = null
        password = ""
    }

    fun submitPasswordLogin() {
        val probe = probeResult ?: return
        val user = username.trim()
        val pass = password
        if (user.isEmpty() || pass.isEmpty() || isSigningIn) return
        isSigningIn = true
        authError = null
        scope.launch {
            try {
                when (
                    val result = container.authRepo.loginPassword(
                        baseUrl = probe.baseUrl,
                        username = user,
                        password = pass,
                        rememberMe = rememberMe,
                        ca = caFor(probe.baseUrl),
                        clientCert = certFor(probe.baseUrl),
                        edge = edgeFor(probe.baseUrl),
                    )
                ) {
                    is LoginResult.Success -> completeSignIn(
                        baseUrl = probe.baseUrl,
                        authMode = AuthMode.JWT,
                        jwt = result.token,
                        savedUsername = if (rememberMe) user else null,
                        savedPassword = if (rememberMe) pass else null,
                        currentUser = result.user,
                    )
                    is LoginResult.Requires2fa -> start2fa(result)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                authError = formatApiError(e)
            } finally {
                isSigningIn = false
            }
        }
    }

    fun submit2fa() {
        val probe = probeResult ?: return
        val challenge = pending2fa ?: return
        val code = twoFaCode.trim()
        if (code.isEmpty() || isSigningIn) return
        isSigningIn = true
        authError = null
        twoFaInfo = null
        scope.launch {
            try {
                val result = container.authRepo.verify2fa(
                    baseUrl = probe.baseUrl,
                    preAuthToken = challenge.preAuthToken,
                    code = code,
                    challengeCookie = challenge.challengeCookie,
                    rememberMe = rememberMe,
                    method = selected2faMethod,
                    ca = caFor(probe.baseUrl),
                    clientCert = certFor(probe.baseUrl),
                    edge = edgeFor(probe.baseUrl),
                )
                completeSignIn(
                    baseUrl = probe.baseUrl,
                    authMode = AuthMode.JWT,
                    jwt = result.token,
                    currentUser = result.user,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isTwoFactorChallengeExpired) {
                    pending2fa = null
                    twoFaCode = ""
                    authError = "Your verification session expired. Please sign in again."
                } else {
                    authError = formatApiError(e)
                }
            } catch (e: Throwable) {
                authError = formatApiError(e)
            } finally {
                isSigningIn = false
            }
        }
    }

    fun resend2faEmail() {
        val probe = probeResult ?: return
        val challenge = pending2fa ?: return
        if (isResending2fa || isSigningIn) return
        isResending2fa = true
        authError = null
        twoFaInfo = null
        scope.launch {
            try {
                val refreshed = container.authRepo.resendEmail2faChallenge(
                    baseUrl = probe.baseUrl,
                    challenge = challenge,
                    ca = caFor(probe.baseUrl),
                    clientCert = certFor(probe.baseUrl),
                    edge = edgeFor(probe.baseUrl),
                )
                pending2fa = refreshed
                twoFaInfo = "A new verification code was sent to your email."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                authError = formatApiError(e)
            } finally {
                isResending2fa = false
            }
        }
    }

    fun submitApiKey() {
        val probe = probeResult ?: return
        val key = apiKey.trim()
        if (key.isEmpty() || isSigningIn) return
        isSigningIn = true
        authError = null
        scope.launch {
            try {
                val user = container.authRepo.verifyApiKey(
                    baseUrl = probe.baseUrl,
                    apiKey = key,
                    ca = caFor(probe.baseUrl),
                    clientCert = certFor(probe.baseUrl),
                    edge = edgeFor(probe.baseUrl),
                )
                completeSignIn(
                    baseUrl = probe.baseUrl,
                    authMode = AuthMode.API_KEY,
                    savedApiKey = key,
                    currentUser = user,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                authError = formatApiError(e)
            } finally {
                isSigningIn = false
            }
        }
    }

    val caPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        tlsError = null
        scope.launch {
            try {
                val (fileName, bytes) = readBoundedBytes(context, uri, CustomCaConfig.MAX_BYTES)
                val pem = String(bytes, Charsets.UTF_8).trim()
                val label = fileName.ifBlank { "custom-ca.pem" }
                withContext(Dispatchers.IO) {
                    TlsFactory.buildTrustManager(CustomCa(label, pem))
                }
                customCa = CustomCaConfig(name = label, pem = pem)
                caModified = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                tlsError = e.message ?: "Invalid custom CA certificate."
            } catch (_: Throwable) {
                tlsError = "Could not parse the selected CA certificate."
            }
        }
    }

    val clientCertPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        tlsError = null
        scope.launch {
            try {
                val (fileName, bytes) = readBoundedBytes(context, uri, ClientCertConfig.MAX_BYTES)
                pendingCertFile = PendingClientCertFile(
                    name = fileName.ifBlank { "client-cert.p12" },
                    dataBase64 = bytes.toByteString().base64(),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                tlsError = e.message ?: "Could not read client certificate."
            } catch (_: Throwable) {
                tlsError = "Could not read the selected client certificate."
            }
        }
    }

    val resolvedHttpsTarget = probeResult?.baseUrl?.let(::httpsHostAndPortOf)
        ?: httpsHostAndPortOf(urlInput)
        ?: lastEdgeTarget

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                PrintbuddyAppLogo(size = 48.dp, cornerRadius = 14.dp)
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Unofficial client for your self-hosted server",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (needsReauth) {
                BannerCard(
                    icon = Icons.Rounded.Info,
                    title = "Sign in required",
                    body = "Your server address and settings were preserved. Sign in again to restore encrypted credentials.",
                    isError = false,
                )
            }

            OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Server address",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { next ->
                            if (next != urlInput) {
                                val prev = urlInput
                                urlInput = next
                                if (prev.isNotBlank() && !isSameServerOriginOrUpgrade(prev, next)) {
                                    apiKey = ""
                                    password = ""
                                }
                                resetProbeState()
                            }
                        },
                        label = { Text(text = "Server URL") },
                        placeholder = { Text(text = "https://printbuddy.example.com") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go,
                            autoCorrectEnabled = false,
                        ),
                        keyboardActions = KeyboardActions(onGo = { runProbe() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { runProbe() },
                        enabled = !isProbing && !isSigningIn && !isScanningQr && urlInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (isProbing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(text = "Connecting…")
                        } else {
                            Text(text = if (probeResult != null) "Test connection" else "Connect")
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            if (isScanningQr || isProbing || isSigningIn) return@FilledTonalButton
                            isScanningQr = true
                            probeError = null
                            authError = null
                            scope.launch {
                                try {
                                    when (val scan = QrCodeScanner.scanQrCode(context)) {
                                        is QrScanOutcome.Scanned -> {
                                            when (
                                                val parsed = PairingPayloadParser.parse(
                                                    raw = scan.rawValue,
                                                    allowBareServerUrl = true,
                                                )
                                            ) {
                                                is PairingParseResult.Valid -> {
                                                    val payload = parsed.payload
                                                    if (payload.source == PairingSource.SERVER_URL ||
                                                        payload.apiKey.isNullOrEmpty()
                                                    ) {
                                                        val prev = urlInput
                                                        urlInput = payload.serverUrl
                                                        if (prev.isNotBlank() &&
                                                            !isSameServerOriginOrUpgrade(prev, payload.serverUrl)
                                                        ) {
                                                            apiKey = ""
                                                            password = ""
                                                        }
                                                        resetProbeState()
                                                        runProbe(payload.serverUrl)
                                                    } else {
                                                        pendingQrPairing = payload
                                                    }
                                                }
                                                is PairingParseResult.Invalid -> {
                                                    probeError = parsed.message
                                                }
                                            }
                                        }
                                        QrScanOutcome.Cancelled -> Unit
                                        is QrScanOutcome.Unavailable -> {
                                            probeError = scan.message
                                        }
                                    }
                                } finally {
                                    isScanningQr = false
                                }
                            }
                        },
                        enabled = !isProbing && !isSigningIn && !isScanningQr,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCodeScanner,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text(text = if (isScanningQr) "Opening scanner…" else "Scan pairing QR code")
                    }
                    Text(
                        text = "Scan the QR code from Printbuddy Settings → Mobile or API Keys.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    val currentProbeError = probeError
                    if (currentProbeError != null) {
                        BannerCard(
                            icon = Icons.Rounded.WarningAmber,
                            title = "Connection failed",
                            body = currentProbeError,
                            isError = true,
                        )
                        val edgeTarget = probeNeedsEdgeSignIn
                        if (edgeTarget != null) {
                            FilledTonalButton(
                                onClick = { edgeWebViewTarget = edgeTarget },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cloud,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                Text(text = "Sign in with Cloudflare Access")
                            }
                        }
                    }
                }
            }

            val activeUrlForUi = probeResult?.baseUrl ?: urlInput
            val differentFromInitial = isDifferentOrigin(activeUrlForUi)
            TlsAndEdgeSection(
                expanded = tlsExpanded,
                onToggleExpanded = { tlsExpanded = !tlsExpanded },
                customCa = caFor(activeUrlForUi),
                clientCert = certFor(activeUrlForUi),
                edgeAccess = edgeFor(activeUrlForUi),
                needsCertReimport = needsCertReimport && !differentFromInitial,
                needsEdgeReimport = needsEdgeReimport && !differentFromInitial,
                httpsTarget = resolvedHttpsTarget,
                error = tlsError,
                onPickCa = { caPicker.launch(arrayOf("*/*")) },
                onPasteCa = {
                    tlsError = null
                    showPasteCaDialog = true
                },
                onRemoveCa = {
                    customCa = null
                    caModified = true
                    tlsError = null
                },
                onPickClientCert = { clientCertPicker.launch(arrayOf("*/*")) },
                onRemoveClientCert = {
                    clientCert = null
                    certModified = true
                    tlsError = null
                },
                onEdgeBrowserSignIn = {
                    val target = resolvedHttpsTarget ?: return@TlsAndEdgeSection
                    edgeWebViewTarget = EdgeSignInTarget(
                        host = target.first,
                        httpsPort = target.second,
                        retryProbeOnSuccess = probeNeedsEdgeSignIn != null,
                    )
                },
                onEdgeServiceToken = { showServiceTokenDialog = true },
                onRemoveEdge = {
                    edgeAccess = null
                    edgeModified = true
                    tlsError = null
                    EdgeCookies.clear()
                },
            )

            val probe = probeResult
            if (probe != null) {
                val flavorLabel = probe.flavor.displayLabel()
                val versionText = probe.serverInfo?.displayVersion ?: probe.version
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (versionText != null) {
                                    "$flavorLabel $versionText"
                                } else {
                                    flavorLabel
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = probe.baseUrl,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                when {
                    probe.blocksForSetup -> {
                        BannerCard(
                            icon = Icons.Rounded.WarningAmber,
                            title = "Server setup incomplete",
                            body = "Finish initial setup in a browser at ${probe.baseUrl} before signing in from the app.",
                            isError = true,
                        )
                    }
                    !probe.authEnabled -> {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "Authentication is disabled on this server.",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Button(
                                    enabled = !isSigningIn,
                                    onClick = {
                                        isSigningIn = true
                                        authError = null
                                        scope.launch {
                                            try {
                                                completeSignIn(
                                                    baseUrl = probe.baseUrl,
                                                    authMode = AuthMode.NONE,
                                                )
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (e: Throwable) {
                                                authError = formatApiError(e)
                                            } finally {
                                                isSigningIn = false
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(text = "Continue")
                                }
                            }
                        }
                    }
                    else -> {
                        OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val challenge = pending2fa
                                if (challenge != null) {
                                    TwoFactorStep(
                                        challenge = challenge,
                                        selectedMethod = selected2faMethod,
                                        onSelectMethod = { method ->
                                            selected2faMethod = method
                                            twoFaCode = ""
                                            authError = null
                                        },
                                        code = twoFaCode,
                                        onCodeChange = { twoFaCode = it },
                                        isVerifying = isSigningIn,
                                        isResending = isResending2fa,
                                        infoMessage = twoFaInfo,
                                        errorMessage = authError,
                                        onVerify = ::submit2fa,
                                        onResendEmail = ::resend2faEmail,
                                        onBack = {
                                            pending2fa = null
                                            twoFaCode = ""
                                            twoFaInfo = null
                                            authError = null
                                        },
                                    )
                                } else {
                                    Text(
                                        text = "Sign in",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )

                                    if (probe.oidcProviders.isNotEmpty()) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            probe.oidcProviders.forEach { provider ->
                                                FilledTonalButton(
                                                    enabled = !isSigningIn,
                                                    onClick = {
                                                        isSigningIn = true
                                                        authError = null
                                                        scope.launch {
                                                            try {
                                                                val authUrl =
                                                                    container.authRepo.oidcAuthorizeUrl(
                                                                        baseUrl = probe.baseUrl,
                                                                        providerId = provider.id,
                                                                        ca = caFor(probe.baseUrl),
                                                                        clientCert = certFor(probe.baseUrl),
                                                                        edge = edgeFor(probe.baseUrl),
                                                                    )
                                                                activeOidc = OidcRequest(
                                                                    providerName = provider.name,
                                                                    authorizeUrl = authUrl,
                                                                    probedBaseUrl = probe.baseUrl,
                                                                )
                                                            } catch (e: CancellationException) {
                                                                throw e
                                                            } catch (e: Throwable) {
                                                                authError = formatApiError(e)
                                                            } finally {
                                                                isSigningIn = false
                                                            }
                                                        }
                                                    },
                                                    modifier = Modifier.fillMaxWidth(),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Rounded.Login,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(ButtonDefaults.IconSize),
                                                    )
                                                    Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                                    Text(
                                                        text = "Sign in with ${provider.name}",
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            HorizontalDivider(modifier = Modifier.weight(1f))
                                            Text(
                                                text = "or",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            HorizontalDivider(modifier = Modifier.weight(1f))
                                        }
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(
                                            selected = authTab == AuthTab.PASSWORD,
                                            onClick = {
                                                authTab = AuthTab.PASSWORD
                                                authError = null
                                            },
                                            label = { Text(text = "Password") },
                                            leadingIcon = if (authTab == AuthTab.PASSWORD) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            } else {
                                                null
                                            },
                                        )
                                        FilterChip(
                                            selected = authTab == AuthTab.API_KEY,
                                            onClick = {
                                                authTab = AuthTab.API_KEY
                                                authError = null
                                            },
                                            label = { Text(text = "API key") },
                                            leadingIcon = if (authTab == AuthTab.API_KEY) {
                                                {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            } else {
                                                null
                                            },
                                        )
                                    }

                                    if (authTab == AuthTab.PASSWORD) {
                                        OutlinedTextField(
                                            value = username,
                                            onValueChange = { username = it },
                                            label = { Text(text = "Username") },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(
                                                imeAction = ImeAction.Next,
                                                autoCorrectEnabled = false,
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        OutlinedTextField(
                                            value = password,
                                            onValueChange = { password = it },
                                            label = { Text(text = "Password") },
                                            singleLine = true,
                                            visualTransformation = if (showPassword) {
                                                VisualTransformation.None
                                            } else {
                                                PasswordVisualTransformation()
                                            },
                                            trailingIcon = {
                                                IconButton(onClick = { showPassword = !showPassword }) {
                                                    Icon(
                                                        imageVector = if (showPassword) {
                                                            Icons.Rounded.VisibilityOff
                                                        } else {
                                                            Icons.Rounded.Visibility
                                                        },
                                                        contentDescription = if (showPassword) {
                                                            "Hide password"
                                                        } else {
                                                            "Show password"
                                                        },
                                                    )
                                                }
                                            },
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Password,
                                                imeAction = ImeAction.Done,
                                                autoCorrectEnabled = false,
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onDone = { submitPasswordLogin() },
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Remember me",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                )
                                                Text(
                                                    text = "Renew session automatically when expired",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Switch(
                                                checked = rememberMe,
                                                onCheckedChange = { rememberMe = it },
                                            )
                                        }
                                        Button(
                                            onClick = ::submitPasswordLogin,
                                            enabled = !isSigningIn &&
                                                username.isNotBlank() &&
                                                password.isNotEmpty(),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            if (isSigningIn) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                            }
                                            Text(text = "Sign in")
                                        }
                                    } else {
                                        OutlinedTextField(
                                            value = apiKey,
                                            onValueChange = { apiKey = it },
                                            label = { Text(text = "API key") },
                                            singleLine = true,
                                            visualTransformation = if (showApiKey) {
                                                VisualTransformation.None
                                            } else {
                                                PasswordVisualTransformation()
                                            },
                                            trailingIcon = {
                                                IconButton(onClick = { showApiKey = !showApiKey }) {
                                                    Icon(
                                                        imageVector = if (showApiKey) {
                                                            Icons.Rounded.VisibilityOff
                                                        } else {
                                                            Icons.Rounded.Visibility
                                                        },
                                                        contentDescription = if (showApiKey) {
                                                            "Hide API key"
                                                        } else {
                                                            "Show API key"
                                                        },
                                                    )
                                                }
                                            },
                                            keyboardOptions = KeyboardOptions(
                                                keyboardType = KeyboardType.Password,
                                                imeAction = ImeAction.Done,
                                                autoCorrectEnabled = false,
                                            ),
                                            keyboardActions = KeyboardActions(
                                                onDone = { submitApiKey() },
                                            ),
                                            supportingText = {
                                                Text(text = "API keys cannot edit printers or server settings.")
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Button(
                                            onClick = ::submitApiKey,
                                            enabled = !isSigningIn && apiKey.isNotBlank(),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            if (isSigningIn) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                )
                                                Spacer(modifier = Modifier.width(10.dp))
                                            }
                                            Text(text = "Sign in with API key")
                                        }
                                    }

                                    val currentAuthError = authError
                                    if (currentAuthError != null) {
                                        BannerCard(
                                            icon = Icons.Rounded.WarningAmber,
                                            title = "Sign-in failed",
                                            body = currentAuthError,
                                            isError = true,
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

    val qrPayload = pendingQrPairing
    if (qrPayload != null) {
        PairingConfirmDialog(
            container = container,
            payload = qrPayload,
            currentProfile = initialProfile,
            caOverride = caFor(qrPayload.serverUrl),
            clientCertOverride = certFor(qrPayload.serverUrl),
            edgeOverride = edgeFor(qrPayload.serverUrl),
            useOverrides = caModified || certModified || edgeModified,
            onPaired = { pendingQrPairing = null },
            onNeedsTlsOrEdge = { failedPayload, err ->
                pendingQrPairing = null
                urlInput = failedPayload.serverUrl
                if (!failedPayload.apiKey.isNullOrBlank()) {
                    apiKey = failedPayload.apiKey
                    authTab = AuthTab.API_KEY
                }
                tlsExpanded = true
                probeResult = null
                probeError = err.takeIf { it.isNotBlank() }
                runProbe(failedPayload.serverUrl)
            },
            onDismiss = { pendingQrPairing = null },
        )
    }

    if (showPasteCaDialog) {
        PasteCaDialog(
            onConfirm = { name, pem ->
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            TlsFactory.buildTrustManager(CustomCa(name, pem))
                        }
                        customCa = CustomCaConfig(name = name, pem = pem)
                        caModified = true
                        tlsError = null
                        showPasteCaDialog = false
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        tlsError = "PEM text does not contain a valid X.509 certificate."
                        showPasteCaDialog = false
                    }
                }
            },
            onDismiss = { showPasteCaDialog = false },
        )
    }

    val certCandidate = pendingCertFile
    if (certCandidate != null) {
        ClientCertPassphraseDialog(
            fileName = certCandidate.name,
            onConfirm = { passphrase ->
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            TlsFactory.buildKeyManagers(
                                ClientCert(
                                    name = certCandidate.name,
                                    pkcs12Base64 = certCandidate.dataBase64,
                                    password = passphrase,
                                ),
                            )
                        }
                        clientCert = ClientCertConfig(
                            name = certCandidate.name,
                            dataBase64 = certCandidate.dataBase64,
                            password = passphrase,
                        )
                        certModified = true
                        tlsError = null
                        pendingCertFile = null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        tlsError = "Could not unlock certificate. Check the file and passphrase."
                        pendingCertFile = null
                    }
                }
            },
            onDismiss = { pendingCertFile = null },
        )
    }

    val activeEdgeTarget = edgeWebViewTarget
    if (activeEdgeTarget != null) {
        EdgeAccessWebViewDialog(
            host = activeEdgeTarget.host,
            httpsPort = activeEdgeTarget.httpsPort,
            clearCookiesFirst = true,
            onSuccess = { session ->
                edgeWebViewTarget = null
                edgeAccess = session
                edgeModified = true
                tlsError = null
                probeNeedsEdgeSignIn = null
                val upgraded = upgradeUrlToHttps(
                    rawUrl = urlInput,
                    host = session.host,
                    httpsPort = activeEdgeTarget.httpsPort,
                )
                urlInput = upgraded
                if (activeEdgeTarget.retryProbeOnSuccess) {
                    runProbe(rawUrl = upgraded, edgeOverride = session)
                }
            },
            onDismiss = { edgeWebViewTarget = null },
        )
    }

    if (showServiceTokenDialog && resolvedHttpsTarget != null) {
        val existingClientId = (edgeFor(probeResult?.baseUrl ?: urlInput) as? EdgeAccessConfig.ServiceToken)
            ?.takeIf { it.host.equals(resolvedHttpsTarget.first, ignoreCase = true) }
            ?.clientId
            .orEmpty()
        EdgeServiceTokenDialog(
            host = resolvedHttpsTarget.first,
            initialClientId = existingClientId,
            onSave = { token ->
                showServiceTokenDialog = false
                edgeAccess = token
                edgeModified = true
                tlsError = null
            },
            onDismiss = { showServiceTokenDialog = false },
        )
    }

    val oidc = activeOidc
    if (oidc != null) {
        OidcWebViewDialog(
            providerName = oidc.providerName,
            authorizeUrl = oidc.authorizeUrl,
            probedBaseUrl = oidc.probedBaseUrl,
            authRepo = container.authRepo,
            edgeSession = edgeFor(oidc.probedBaseUrl) as? EdgeAccessConfig.BrowserSession,
            onToken = { token ->
                activeOidc = null
                isSigningIn = true
                authError = null
                scope.launch {
                    try {
                        when (
                            val result = container.authRepo.exchangeOidcToken(
                                baseUrl = oidc.probedBaseUrl,
                                token = token,
                                rememberMe = true,
                                ca = caFor(oidc.probedBaseUrl),
                                clientCert = certFor(oidc.probedBaseUrl),
                                edge = edgeFor(oidc.probedBaseUrl),
                            )
                        ) {
                            is LoginResult.Success -> completeSignIn(
                                baseUrl = oidc.probedBaseUrl,
                                authMode = AuthMode.JWT,
                                jwt = result.token,
                                currentUser = result.user,
                            )
                            is LoginResult.Requires2fa -> start2fa(result)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        authError = formatApiError(e)
                    } finally {
                        isSigningIn = false
                    }
                }
            },
            onError = { message ->
                activeOidc = null
                authError = message
            },
            onBlocked = {
                activeOidc = null
                authError = "Sign-in was blocked because the redirect used an unsafe scheme or downgraded from HTTPS."
            },
            onDismiss = { activeOidc = null },
        )
    }
}

@Composable
private fun TlsAndEdgeSection(
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    customCa: CustomCaConfig?,
    clientCert: ClientCertConfig?,
    edgeAccess: EdgeAccessConfig?,
    needsCertReimport: Boolean,
    needsEdgeReimport: Boolean,
    httpsTarget: Pair<String, Int?>?,
    error: String?,
    onPickCa: () -> Unit,
    onPasteCa: () -> Unit,
    onRemoveCa: () -> Unit,
    onPickClientCert: () -> Unit,
    onRemoveClientCert: () -> Unit,
    onEdgeBrowserSignIn: () -> Unit,
    onEdgeServiceToken: () -> Unit,
    onRemoveEdge: () -> Unit,
) {
    val context = LocalContext.current
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TLS & Cloudflare Access",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val summary = buildList {
                        if (customCa != null) add("Custom CA")
                        if (clientCert != null) add("Client cert")
                        if (edgeAccess != null) add("Cloudflare Access")
                    }.ifEmpty { listOf("Optional") }.joinToString(" · ")
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HorizontalDivider()

                    // Custom CA PEM
                    CredentialHeaderRow(
                        icon = Icons.Rounded.Lock,
                        title = "Custom CA certificate",
                        subtitle = customCa?.name ?: "System trust anchors only",
                        onRemove = if (customCa != null) onRemoveCa else null,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onPickCa, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.UploadFile,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Pick PEM", maxLines = 1)
                        }
                        OutlinedButton(onClick = onPasteCa, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Paste PEM", maxLines = 1)
                        }
                    }

                    HorizontalDivider()

                    // Client certificate PKCS#12
                    CredentialHeaderRow(
                        icon = Icons.Rounded.VpnKey,
                        title = "Client certificate (mTLS)",
                        subtitle = clientCert?.name ?: "Not configured",
                        onRemove = if (clientCert != null) onRemoveClientCert else null,
                    )
                    if (needsCertReimport && clientCert == null) {
                        Text(
                            text = "Re-import your PKCS#12 certificate to restore mutual TLS.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    OutlinedButton(onClick = onPickClientCert, modifier = Modifier.fillMaxWidth()) {
                        Icon(
                            imageVector = Icons.Rounded.UploadFile,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Select .p12 or .pfx file")
                    }

                    HorizontalDivider()

                    // Cloudflare Access
                    val edgeSubtitle = when (edgeAccess) {
                        is EdgeAccessConfig.BrowserSession -> {
                            val exp = edgeAccess.expiresAtMs?.let { ms ->
                                if (edgeAccess.isExpired()) {
                                    "expired"
                                } else {
                                    "expires ${DateTimeUtils.formatShortDateTime(ms, DateFormat.is24HourFormat(context))}"
                                }
                            }
                            if (exp != null) {
                                "Browser session · ${edgeAccess.host} ($exp)"
                            } else {
                                "Browser session · ${edgeAccess.host}"
                            }
                        }
                        is EdgeAccessConfig.ServiceToken -> "Service token · ${edgeAccess.host}"
                        null -> "Not configured"
                    }
                    CredentialHeaderRow(
                        icon = Icons.Rounded.Cloud,
                        title = "Cloudflare Access",
                        subtitle = edgeSubtitle,
                        onRemove = if (edgeAccess != null) onRemoveEdge else null,
                    )
                    if (needsEdgeReimport && edgeAccess == null) {
                        Text(
                            text = "Re-authenticate with Cloudflare Access after upgrading.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    val httpsAvailable = httpsTarget != null
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = httpsAvailable,
                            onClick = onEdgeBrowserSignIn,
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(text = "Browser sign-in", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            enabled = httpsAvailable,
                            onClick = onEdgeServiceToken,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                modifier = Modifier.size(ButtonDefaults.IconSize),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Service token", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (!httpsAvailable) {
                        Text(
                            text = "Enter an https:// server URL to configure Cloudflare Access.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (error != null) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CredentialHeaderRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onRemove: (() -> Unit)?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Remove",
                )
            }
        }
    }
}

@Composable
private fun TwoFactorStep(
    challenge: LoginResult.Requires2fa,
    selectedMethod: TwoFactorMethod,
    onSelectMethod: (TwoFactorMethod) -> Unit,
    code: String,
    onCodeChange: (String) -> Unit,
    isVerifying: Boolean,
    isResending: Boolean,
    infoMessage: String?,
    errorMessage: String?,
    onVerify: () -> Unit,
    onResendEmail: () -> Unit,
    onBack: () -> Unit,
) {
    val activeMethod = if (selectedMethod in challenge.methods) {
        selectedMethod
    } else {
        challenge.methods.firstOrNull() ?: TwoFactorMethod.TOTP
    }

    Text(
        text = "Two-factor authentication",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )

    if (challenge.methods.size > 1) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            challenge.methods.forEach { method ->
                val label = when (method) {
                    TwoFactorMethod.TOTP -> "Authenticator"
                    TwoFactorMethod.EMAIL -> "Email"
                    TwoFactorMethod.BACKUP -> "Backup code"
                }
                FilterChip(
                    selected = method == activeMethod,
                    onClick = { onSelectMethod(method) },
                    label = { Text(text = label) },
                )
            }
        }
    }

    val fieldLabel = when (activeMethod) {
        TwoFactorMethod.TOTP -> "Authenticator code"
        TwoFactorMethod.EMAIL -> "Email verification code"
        TwoFactorMethod.BACKUP -> "Backup code"
    }
    OutlinedTextField(
        value = code,
        onValueChange = { raw ->
            val maxLen = if (activeMethod == TwoFactorMethod.BACKUP) 16 else activeMethod.codeLength
            val filtered = if (activeMethod.isNumeric) {
                raw.filter { it.isDigit() }.take(maxLen)
            } else {
                raw.trim().take(maxLen)
            }
            onCodeChange(filtered)
        },
        label = { Text(text = fieldLabel) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (activeMethod.isNumeric) KeyboardType.Number else KeyboardType.Ascii,
            imeAction = ImeAction.Done,
            autoCorrectEnabled = false,
        ),
        keyboardActions = KeyboardActions(onDone = { onVerify() }),
        modifier = Modifier.fillMaxWidth(),
    )

    if (infoMessage != null) {
        Text(
            text = infoMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    if (errorMessage != null) {
        BannerCard(
            icon = Icons.Rounded.WarningAmber,
            title = "Verification failed",
            body = errorMessage,
            isError = true,
        )
    }

    Button(
        onClick = onVerify,
        enabled = !isVerifying && code.isNotBlank(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (isVerifying) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(modifier = Modifier.width(10.dp))
        }
        Text(text = "Verify")
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onBack, enabled = !isVerifying) {
            Text(text = "Back")
        }
        if (TwoFactorMethod.EMAIL in challenge.methods && activeMethod == TwoFactorMethod.EMAIL) {
            TextButton(onClick = onResendEmail, enabled = !isResending && !isVerifying) {
                Text(text = if (isResending) "Sending…" else "Resend email code")
            }
        }
    }
}

@Composable
private fun PasteCaDialog(
    onConfirm: (name: String, pem: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf("custom-ca.pem") }
    var pem by remember { mutableStateOf("") }
    var sizeError by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Paste CA certificate") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(text = "Label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pem,
                    onValueChange = {
                        pem = it
                        sizeError = false
                    },
                    label = { Text(text = "PEM certificate") },
                    placeholder = { Text(text = "-----BEGIN CERTIFICATE-----") },
                    isError = sizeError,
                    supportingText = if (sizeError) {
                        { Text(text = "PEM exceeds ${CustomCaConfig.MAX_BYTES / 1024} KB limit.") }
                    } else {
                        null
                    },
                    minLines = 5,
                    maxLines = 10,
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = pem.isNotBlank(),
                onClick = {
                    val trimmedPem = pem.trim()
                    if (trimmedPem.toByteArray(Charsets.UTF_8).size <= CustomCaConfig.MAX_BYTES) {
                        onConfirm(name.trim().ifEmpty { "custom-ca.pem" }, trimmedPem)
                    } else {
                        sizeError = true
                    }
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

@Composable
private fun ClientCertPassphraseDialog(
    fileName: String,
    onConfirm: (passphrase: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var passphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Unlock certificate") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Enter the passphrase for $fileName (leave blank if unprotected).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    label = { Text(text = "Passphrase") },
                    singleLine = true,
                    visualTransformation = if (showPassphrase) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { showPassphrase = !showPassphrase }) {
                            Icon(
                                imageVector = if (showPassphrase) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = if (showPassphrase) {
                                    "Hide passphrase"
                                } else {
                                    "Show passphrase"
                                },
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = passphrase
                    passphrase = ""
                    onConfirm(value)
                },
            ) {
                Text(text = "Import")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    passphrase = ""
                    onDismiss()
                },
            ) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
internal fun BannerCard(
    icon: ImageVector,
    title: String,
    body: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    val containerColor = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.secondaryContainer
    }
    val contentColor = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onSecondaryContainer
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .padding(top = 1.dp)
                    .size(20.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                )
            }
        }
    }
}

internal fun ServerFlavor?.displayLabel(): String = when (this) {
    ServerFlavor.PRINTBUDDY -> "Printbuddy"
    ServerFlavor.BAMBUDDY -> "Bambuddy"
    ServerFlavor.OTHER -> "Server"
    null -> "Unknown"
}

private suspend fun readBoundedBytes(
    context: Context,
    uri: Uri,
    maxBytes: Int,
): Pair<String, ByteArray> = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val fileName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.trim()?.takeIf { it.isNotEmpty() }
            else null
        } ?: "certificate"
    val stream = resolver.openInputStream(uri)
        ?: throw IllegalStateException("Could not open selected file.")
    val out = ByteArrayOutputStream()
    stream.use { input ->
        val buf = ByteArray(4096)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException("File exceeds ${maxBytes / 1024} KB limit.")
            }
            out.write(buf, 0, read)
        }
    }
    val bytes = out.toByteArray()
    require(bytes.isNotEmpty()) { "Selected file is empty." }
    fileName to bytes
}
