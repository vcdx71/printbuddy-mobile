package tech.printbuddy.mobile.phone.ui.printers

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tech.printbuddy.mobile.phone.Session
import tech.printbuddy.mobile.phone.data.model.PrinterHaSelectState
import tech.printbuddy.mobile.phone.data.net.ApiErrorCode
import tech.printbuddy.mobile.phone.data.net.ApiException
import tech.printbuddy.mobile.phone.data.store.CurrentUser
import tech.printbuddy.mobile.phone.data.store.Permissions
import tech.printbuddy.mobile.phone.ui.common.CameraHttpException
import tech.printbuddy.mobile.phone.ui.common.PhoneCameraViewer

private const val HA_SELECT_POLL_INTERVAL_MS = 15_000L
private const val FEEDBACK_DURATION_MS = 2_500L

private data class CameraSelectFeedback(
    val message: String,
    val isError: Boolean,
    val nonce: Int,
)

@Composable
fun PrinterCameraScreen(
    session: Session,
    printerId: Int,
    printerName: String,
    onBack: () -> Unit,
    currentUser: CurrentUser? = null,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val title = remember(printerId, printerName) {
        printerName.trim().ifEmpty { "Printer #$printerId" }
    }
    val canReadSelects = remember(currentUser, session.profile.authMode) {
        hasPermission(currentUser, session.profile.authMode, Permissions.SMART_PLUGS_READ)
    }
    val canControlSelects = remember(currentUser, session.profile.authMode) {
        hasPermission(currentUser, session.profile.authMode, Permissions.SMART_PLUGS_CONTROL)
    }

    var selects by remember(session.api, printerId) {
        mutableStateOf<List<PrinterHaSelectState>>(emptyList())
    }
    var pendingIds by remember(session.api, printerId) {
        mutableStateOf<Set<Int>>(emptySet())
    }
    var openMenuId by remember(session.api, printerId) {
        mutableStateOf<Int?>(null)
    }
    var feedback by remember(session.api, printerId) {
        mutableStateOf<CameraSelectFeedback?>(null)
    }
    var feedbackNonce by remember(session.api, printerId) {
        mutableIntStateOf(0)
    }

    val currentPendingIds by rememberUpdatedState(pendingIds)
    val activeApi by rememberUpdatedState(session.api)
    val activePrinterId by rememberUpdatedState(printerId)

    LaunchedEffect(lifecycleOwner, session.api, printerId, canReadSelects) {
        if (!canReadSelects || printerId <= 0) {
            selects = emptyList()
            return@LaunchedEffect
        }
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                try {
                    val fetched = session.extras.getHaSelectStates(printerId, surface = "camera")
                    selects = mergeHaSelectStates(selects, fetched, currentPendingIds)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiException) {
                    if (e.isHaSelectsUnsupported() || e.isForbidden) {
                        selects = emptyList()
                        return@repeatOnLifecycle
                    }
                } catch (_: Throwable) {
                    // Keep previously loaded controls visible on transient blips.
                }
                delay(HA_SELECT_POLL_INTERVAL_MS)
            }
        }
    }

    LaunchedEffect(selects, canControlSelects) {
        val currentOpen = openMenuId ?: return@LaunchedEffect
        val item = selects.firstOrNull { it.id == currentOpen }
        if (item == null || !canControlSelects || !item.reachable || item.options.isEmpty()) {
            openMenuId = null
        }
    }

    LaunchedEffect(feedback?.nonce) {
        val shown = feedback ?: return@LaunchedEffect
        delay(FEEDBACK_DURATION_MS)
        if (feedback?.nonce == shown.nonce) feedback = null
    }

    fun chooseOption(item: PrinterHaSelectState, option: String) {
        openMenuId = null
        if (!canControlSelects || option == item.activeOption || item.id in pendingIds) return
        val reqApi = session.api
        val reqPrinterId = printerId
        pendingIds = pendingIds + item.id
        scope.launch {
            try {
                val updated = session.extras.chooseHaSelectOption(item.id, option)
                if (activeApi !== reqApi || activePrinterId != reqPrinterId) return@launch
                selects = selects.map { if (it.id == updated.id) updated else it }
                val nextNonce = ++feedbackNonce
                feedback = CameraSelectFeedback(
                    message = "${updated.name}: ${updated.state ?: option}",
                    isError = false,
                    nonce = nextNonce,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (activeApi !== reqApi || activePrinterId != reqPrinterId) return@launch
                val detail = e.detail?.trim()?.takeIf { it.isNotEmpty() }
                val nextNonce = ++feedbackNonce
                feedback = CameraSelectFeedback(
                    message = detail ?: "Couldn't update ${item.name}",
                    isError = true,
                    nonce = nextNonce,
                )
                if (e.statusCode in setOf(404, 422, 503)) {
                    runCatching {
                        session.extras.getHaSelectStates(reqPrinterId, surface = "camera")
                    }.onSuccess { refreshed ->
                        if (activeApi === reqApi && activePrinterId == reqPrinterId) {
                            selects = mergeHaSelectStates(
                                selects,
                                refreshed,
                                currentPendingIds - item.id,
                            )
                        }
                    }
                }
            } catch (_: Throwable) {
                if (activeApi !== reqApi || activePrinterId != reqPrinterId) return@launch
                val nextNonce = ++feedbackNonce
                feedback = CameraSelectFeedback(
                    message = "Couldn't update ${item.name}",
                    isError = true,
                    nonce = nextNonce,
                )
            } finally {
                if (activeApi === reqApi && activePrinterId == reqPrinterId) {
                    pendingIds = pendingIds - item.id
                }
            }
        }
    }

    val extraControls: (@Composable (onInteract: () -> Unit) -> Unit)? = if (selects.isEmpty()) {
        null
    } else {
        { onInteract ->
            CameraHaSelectBar(
                selects = selects,
                pendingIds = pendingIds,
                openMenuId = openMenuId,
                canControl = canControlSelects,
                onOpenMenu = { id ->
                    openMenuId = id
                    onInteract()
                },
                onDismissMenu = {
                    openMenuId = null
                    onInteract()
                },
                onSelectOption = { item, option ->
                    onInteract()
                    chooseOption(item, option)
                },
            )
        }
    }

    val currentFeedback = feedback
    val statusBanner: (@Composable () -> Unit)? = if (currentFeedback == null) {
        null
    } else {
        {
            val bg = if (currentFeedback.isError) {
                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.94f)
            } else {
                Color.Black.copy(alpha = 0.8f)
            }
            val fg = if (currentFeedback.isError) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                Color.White
            }
            Text(
                text = currentFeedback.message,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(bg)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }

    PhoneCameraViewer(
        title = title,
        streamCamera = { onFrame ->
            try {
                session.api.streamCamera(printerId) { frame -> onFrame(frame) }
            } catch (e: ApiException) {
                throw e.toCameraException()
            }
        },
        fetchSnapshot = {
            try {
                session.api.fetchCameraSnapshot(printerId)
            } catch (e: ApiException) {
                throw e.toCameraException()
            }
        },
        onClose = onBack,
        onAuthRefresh = {
            session.api.invalidateCameraToken()
            session.api.cameraStreamToken(forceRefresh = true)
        },
        holdHudVisible = openMenuId != null,
        extraControls = extraControls,
        statusBanner = statusBanner,
        modifier = modifier,
    )
}

@Composable
private fun CameraHaSelectBar(
    selects: List<PrinterHaSelectState>,
    pendingIds: Set<Int>,
    openMenuId: Int?,
    canControl: Boolean,
    onOpenMenu: (Int) -> Unit,
    onDismissMenu: () -> Unit,
    onSelectOption: (PrinterHaSelectState, String) -> Unit,
) {
    val buttonColors = ButtonDefaults.filledTonalButtonColors(
        containerColor = Color.Black.copy(alpha = 0.65f),
        contentColor = Color.White,
        disabledContainerColor = Color.Black.copy(alpha = 0.42f),
        disabledContentColor = Color.White.copy(alpha = 0.45f),
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        for (item in selects) {
            val isPending = item.id in pendingIds
            val enabled = canControl && item.reachable && item.options.isNotEmpty() && !isPending
            val valueLabel = when {
                !item.reachable -> "Unavailable"
                item.activeOption != null -> item.activeOption
                item.state != null -> item.state
                else -> null
            }
            val buttonLabel = if (valueLabel != null) "${item.name}: $valueLabel" else item.name
            val expanded = openMenuId == item.id && enabled

            Box {
                FilledTonalButton(
                    onClick = { onOpenMenu(item.id) },
                    enabled = enabled,
                    colors = buttonColors,
                    contentPadding = PaddingValues(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    modifier = Modifier.semantics { contentDescription = buttonLabel },
                ) {
                    if (isPending) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = buttonLabel,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 240.dp),
                    )
                    Icon(
                        imageVector = Icons.Rounded.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = onDismissMenu,
                ) {
                    for (option in item.options) {
                        val isSelected = item.activeOption == option
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            trailingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            onClick = { onSelectOption(item, option) },
                        )
                    }
                }
            }
        }
    }
}

internal fun mergeHaSelectStates(
    current: List<PrinterHaSelectState>,
    fetched: List<PrinterHaSelectState>,
    pendingIds: Set<Int>,
): List<PrinterHaSelectState> {
    if (pendingIds.isEmpty() || current.isEmpty()) return fetched
    val currentById = current.associateBy { it.id }
    return fetched.map { item ->
        if (item.id in pendingIds) currentById[item.id] ?: item else item
    }
}

private fun ApiException.isHaSelectsUnsupported(): Boolean =
    isRouteAbsent || statusCode == 501 || code == ApiErrorCode.MALFORMED_RESPONSE

private fun ApiException.toCameraException(): Exception = when {
    isUnauthorized -> CameraHttpException(401, detail)
    isForbidden -> CameraHttpException(403, detail)
    statusCode != null -> CameraHttpException(statusCode, detail)
    else -> this
}
