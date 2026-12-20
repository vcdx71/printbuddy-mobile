package tech.printbuddy.mobile.phone.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.phone.PrintbuddyContainer
import tech.printbuddy.mobile.phone.bg.EdgeCookies
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.net.PairingPayload
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.ClientCertConfig
import tech.printbuddy.mobile.phone.data.store.CustomCaConfig
import tech.printbuddy.mobile.phone.data.store.EdgeAccessConfig
import tech.printbuddy.mobile.phone.data.store.ServerProfile

/**
 * Confirmation and live connection dialog for a QR-scanned or `printbuddy://`
 * deep-linked server pairing payload. Always asks the user to confirm the target
 * host before probing or replacing any existing server configuration.
 */
@Composable
internal fun PairingConfirmDialog(
    container: PrintbuddyContainer,
    payload: PairingPayload,
    currentProfile: ServerProfile?,
    caOverride: CustomCaConfig? = null,
    clientCertOverride: ClientCertConfig? = null,
    edgeOverride: EdgeAccessConfig? = null,
    useOverrides: Boolean = false,
    onPaired: () -> Unit,
    onNeedsTlsOrEdge: ((PairingPayload, String) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var connecting by remember(payload) { mutableStateOf(false) }
    var errorMessage by remember(payload) { mutableStateOf<String?>(null) }
    var needsTlsSetup by remember(payload) { mutableStateOf(false) }

    val existingBaseUrl = currentProfile?.baseUrl.orEmpty()
    val replacingServer = existingBaseUrl.isNotBlank() &&
        !isSameServerOriginOrUpgrade(existingBaseUrl, payload.serverUrl)

    fun startPairing() {
        val key = payload.apiKey?.trim().orEmpty()
        if (connecting) return
        connecting = true
        errorMessage = null
        needsTlsSetup = false

        scope.launch {
            try {
                val sameOriginAsExisting = existingBaseUrl.isNotBlank() &&
                    isSameServerOriginOrUpgrade(existingBaseUrl, payload.serverUrl)
                val stored = if (!useOverrides && sameOriginAsExisting) {
                    withContext(Dispatchers.IO) { container.store.loadCredentials(existingBaseUrl) }
                } else {
                    null
                }
                val activeCa = if (useOverrides) caOverride else stored?.ca
                val activeCert = if (useOverrides) clientCertOverride else stored?.clientCert
                val rawEdge = if (useOverrides) edgeOverride else stored?.edge
                val activeEdge = rawEdge?.takeIf { it.appliesTo(payload.serverUrl) }

                val probe = container.authRepo.probeServer(
                    baseUrl = payload.serverUrl,
                    ca = activeCa,
                    clientCert = activeCert,
                    edge = activeEdge,
                )
                if (probe.blocksForSetup) {
                    errorMessage = "Finish initial setup in a browser at ${probe.baseUrl} before pairing."
                    return@launch
                }

                val effectiveEdge = rawEdge?.takeIf { it.appliesTo(probe.baseUrl) }
                val authMode: AuthMode
                val verifiedUser = if (!probe.authEnabled) {
                    authMode = AuthMode.NONE
                    null
                } else {
                    if (key.isEmpty()) {
                        errorMessage = "This server requires authentication, but the QR code has no API key."
                        return@launch
                    }
                    authMode = AuthMode.API_KEY
                    container.authRepo.verifyApiKey(
                        baseUrl = probe.baseUrl,
                        apiKey = key,
                        ca = activeCa,
                        clientCert = activeCert,
                        edge = effectiveEdge,
                    )
                }

                val normalizedBase = ServerProfile.normalizeBaseUrl(probe.baseUrl)
                    .ifEmpty { probe.baseUrl.trimEnd('/') }
                val differentOrigin = existingBaseUrl.isNotBlank() &&
                    !isSameServerOriginOrUpgrade(existingBaseUrl, normalizedBase)
                val newProfile = ServerProfile(
                    baseUrl = normalizedBase,
                    authMode = authMode,
                    label = currentProfile?.takeIf { it.baseUrl == normalizedBase }?.label,
                )
                // Abort if a newer pairing payload replaced or dismissed this dialog before saving.
                coroutineContext.ensureActive()
                // Commit store write + container activation atomically so composition disposal
                // cannot leave saved config pointing at the new server while the old session runs.
                withContext(NonCancellable) {
                    withContext(Dispatchers.IO) {
                        container.store.saveConfig(
                            profile = newProfile,
                            apiKey = if (authMode == AuthMode.API_KEY) key else null,
                            jwt = null,
                            username = null,
                            password = null,
                            ca = activeCa,
                            clientCert = activeCert,
                            edge = effectiveEdge,
                            updateCa = useOverrides || differentOrigin,
                            updateClientCert = useOverrides || differentOrigin,
                            updateEdge = useOverrides || differentOrigin,
                        )
                        container.store.clearRememberedLogin()
                    }
                    if (differentOrigin && effectiveEdge == null) {
                        EdgeCookies.clear()
                    }
                    container.activateServer(
                        profile = newProfile,
                        currentUser = verifiedUser,
                        serverInfo = probe.serverInfo,
                    )
                }
                onPaired()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                val formatted = formatApiError(e)
                errorMessage = formatted
                needsTlsSetup = e.code in setOf(
                    ApiErrorCode.BAD_CERTIFICATE,
                    ApiErrorCode.CLIENT_CERT_REFUSED,
                    ApiErrorCode.EDGE_ACCESS_REQUIRED,
                    ApiErrorCode.EDGE_ACCESS_REJECTED,
                )
            } catch (e: Throwable) {
                errorMessage = formatApiError(e)
            } finally {
                connecting = false
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!connecting) onDismiss() },
        icon = {
            Icon(
                imageVector = Icons.Rounded.QrCode2,
                contentDescription = null,
            )
        },
        title = {
            Text(
                text = if (replacingServer) "Switch Printbuddy server?" else "Pair with server?",
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (payload.isHttps) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = null,
                                tint = if (payload.isHttps) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = payload.hostDisplay,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = payload.serverUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val transportLabel = if (payload.isHttps) "HTTPS" else "Plain HTTP (LAN)"
                        val keyLabel = if (!payload.apiKey.isNullOrBlank()) {
                            "API key included"
                        } else {
                            "No API key"
                        }
                        Text(
                            text = "$transportLabel · $keyLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (replacingServer && currentProfile != null) {
                    Text(
                        text = "You are currently connected to ${currentProfile.displayName}. Connecting will replace your saved server and credentials on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (payload.isLoopbackHost) {
                    BannerCard(
                        icon = Icons.Rounded.WarningAmber,
                        title = "Localhost address",
                        body = "This QR points to ${payload.hostDisplay}, which usually isn't reachable from your phone. Open Printbuddy using its LAN IP or domain before generating the QR.",
                        isError = false,
                    )
                }

                val err = errorMessage
                if (err != null) {
                    BannerCard(
                        icon = Icons.Rounded.WarningAmber,
                        title = "Could not connect",
                        body = err,
                        isError = true,
                    )
                }
            }
        },
        confirmButton = {
            if (needsTlsSetup && onNeedsTlsOrEdge != null) {
                Button(
                    enabled = !connecting,
                    onClick = { onNeedsTlsOrEdge(payload, errorMessage.orEmpty()) },
                ) {
                    Text(if (replacingServer) "Sign out & configure TLS" else "Configure TLS / Access")
                }
            } else {
                Button(
                    enabled = !connecting,
                    onClick = ::startPairing,
                ) {
                    if (connecting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Connecting…")
                    } else {
                        Text("Connect")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !connecting) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
