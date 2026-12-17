package tech.printbuddy.mobile.wear.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.wear.data.HaSelectState
import tech.printbuddy.mobile.wear.data.WearHttpException
import tech.printbuddy.mobile.wear.state.WearAppState
import tech.printbuddy.mobile.wear.state.WearFleetController
import tech.printbuddy.mobile.wear.state.drawableFleet

private enum class CameraFeedMode { CONNECTING, LIVE, SNAPSHOT, ERROR }

private const val MAX_ZOOM = 3.5f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val MIN_FRAME_INTERVAL_MS = 120L
private const val MJPEG_RETRY_DELAY_MS = 1_500L
private const val SNAPSHOT_INTERVAL_MS = 5_000L
private const val HUD_AUTO_HIDE_MS = 3_000L
private const val HA_SELECT_POLL_INTERVAL_MS = 15_000L

@Composable
fun CameraScreen(
    printerId: Int,
    printerName: String,
    controller: WearFleetController,
    appState: WearAppState,
    onFeedback: (WearFeedback) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val isDemo = appState.profile?.isDemo == true
    val livePrinter = appState.fleet.drawableFleet?.byId(printerId)
    val displayName = livePrinter?.printer?.name ?: printerName
    val isConnected = livePrinter?.status?.connected != false

    var frame by remember(printerId) { mutableStateOf<ImageBitmap?>(null) }
    var mode by remember(printerId) { mutableStateOf(CameraFeedMode.CONNECTING) }
    var errorMessage by remember(printerId) { mutableStateOf<String?>(null) }
    var canRetry by remember(printerId) { mutableStateOf(true) }
    var cropToFill by remember { mutableStateOf(true) }
    var showHud by remember { mutableStateOf(true) }
    var hudNonce by remember { mutableIntStateOf(0) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var scale by remember(printerId) { mutableFloatStateOf(1f) }
    var offset by remember(printerId) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var isResumed by remember { mutableStateOf(false) }
    var haSelects by remember(printerId) { mutableStateOf<List<HaSelectState>>(emptyList()) }
    var pendingSelectId by remember(printerId) { mutableStateOf<Int?>(null) }
    var showSelectPicker by remember(printerId) { mutableStateOf(false) }
    var activeSelectId by remember(printerId) { mutableStateOf<Int?>(null) }
    val currentPendingSelectId by rememberUpdatedState(pendingSelectId)
    val currentPrinterId by rememberUpdatedState(printerId)

    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(showSelectPicker) {
        if (!showSelectPicker) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE -> isResumed = false
                else -> Unit
            }
        }
        isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val keepOn = isResumed && (mode == CameraFeedMode.LIVE || mode == CameraFeedMode.SNAPSHOT || mode == CameraFeedMode.CONNECTING) && !isDemo
    DisposableEffect(view, keepOn) {
        if (keepOn) view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    // Reset zoom whenever the picture is replaced by an error state.
    LaunchedEffect(mode) {
        if (mode == CameraFeedMode.ERROR && frame == null) {
            scale = 1f
            offset = Offset.Zero
            showHud = true
        }
    }

    // Auto-hide HUD while video is playing so the round face stays unobstructed.
    LaunchedEffect(showHud, hudNonce, mode, showSelectPicker) {
        if (showHud && !showSelectPicker && (mode == CameraFeedMode.LIVE || mode == CameraFeedMode.SNAPSHOT)) {
            delay(HUD_AUTO_HIDE_MS)
            showHud = false
        }
    }

    LaunchedEffect(lifecycleOwner, printerId, isDemo) {
        if (isDemo || printerId <= 0) {
            haSelects = emptyList()
            return@LaunchedEffect
        }
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val source = controller.cameraSource() ?: return@repeatOnLifecycle
            while (true) {
                try {
                    val fetched = source.getCameraHaSelects(printerId)
                    val pending = currentPendingSelectId
                    haSelects = if (pending != null) {
                        fetched.map { item ->
                            if (item.id == pending) haSelects.firstOrNull { it.id == pending } ?: item else item
                        }
                    } else {
                        fetched
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: WearHttpException) {
                    if (e.statusCode in setOf(403, 404, 405, 501)) {
                        haSelects = emptyList()
                        return@repeatOnLifecycle
                    }
                } catch (_: JSONException) {
                    haSelects = emptyList()
                    return@repeatOnLifecycle
                } catch (_: Throwable) {
                    // Keep previously loaded selects visible on transient errors.
                }
                delay(HA_SELECT_POLL_INTERVAL_MS)
            }
        }
    }

    fun chooseHaSelectOption(item: HaSelectState, option: String) {
        showSelectPicker = false
        activeSelectId = null
        hudNonce++
        if (option == item.activeOption || pendingSelectId != null) return
        val source = controller.cameraSource() ?: return
        val reqPrinterId = printerId
        pendingSelectId = item.id
        scope.launch {
            try {
                val updated = source.chooseHaSelectOption(item.id, option)
                if (currentPrinterId != reqPrinterId) return@launch
                haSelects = haSelects.map { if (it.id == updated.id) updated else it }
                onFeedback(WearFeedback("${updated.name}: ${updated.state ?: option}", isError = false))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (currentPrinterId != reqPrinterId) return@launch
                onFeedback(WearFeedback(formatActionError(context, e), isError = true))
                if (e is WearHttpException && e.statusCode in setOf(404, 422, 503)) {
                    runCatching { source.getCameraHaSelects(reqPrinterId) }.onSuccess { refreshed ->
                        if (currentPrinterId == reqPrinterId) haSelects = refreshed
                    }
                }
            } finally {
                if (currentPrinterId == reqPrinterId && pendingSelectId == item.id) {
                    pendingSelectId = null
                }
            }
        }
    }

    LaunchedEffect(printerId, refreshNonce, isDemo) {
        if (isDemo) {
            if (isConnected) {
                mode = CameraFeedMode.LIVE
                errorMessage = null
            } else {
                mode = CameraFeedMode.ERROR
                errorMessage = context.getString(R.string.camera_demo_unavailable)
                canRetry = false
            }
            return@LaunchedEffect
        }

        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val source = controller.cameraSource()
            if (source == null) {
                mode = CameraFeedMode.ERROR
                errorMessage = context.getString(R.string.camera_error)
                canRetry = true
                return@repeatOnLifecycle
            }

            var lastDecodeMs = 0L
            var checkedPhoneForAuth = false
            var mjpegAttempts = 0

            suspend fun decodeAndApply(bytes: ByteArray, nextMode: CameraFeedMode, throttle: Boolean) {
                val now = SystemClock.elapsedRealtime()
                if (throttle && frame != null && now - lastDecodeMs < MIN_FRAME_INTERVAL_MS) {
                    return
                }
                val maxDim = if (scale > 1.35f) 960 else 512
                val decoded = withContext(Dispatchers.Default) {
                    decodeDownsampledBitmap(bytes, maxDim)
                } ?: return
                lastDecodeMs = SystemClock.elapsedRealtime()
                frame = decoded.asImageBitmap()
                mode = nextMode
                errorMessage = null
            }

            // Phase 1: live MJPEG (one retry on transient drop, one phone-config check on 401).
            var enterSnapshotFallback = false
            while (currentCoroutineContext().isActive && !enterSnapshotFallback) {
                mode = if (frame == null) CameraFeedMode.CONNECTING else mode
                errorMessage = null
                canRetry = true
                mjpegAttempts++
                try {
                    source.streamCamera(printerId) { bytes ->
                        decodeAndApply(bytes, CameraFeedMode.LIVE, throttle = true)
                    }
                    // Clean EOF: retry once if we never got a frame, else switch to snapshot polling.
                    if (mjpegAttempts == 1 && frame == null) {
                        delay(MJPEG_RETRY_DELAY_MS)
                    } else {
                        enterSnapshotFallback = true
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: WearHttpException) {
                    if (e.statusCode == 403) {
                        mode = CameraFeedMode.ERROR
                        errorMessage = e.detail ?: context.getString(R.string.camera_no_permission)
                        canRetry = false
                        return@repeatOnLifecycle
                    }
                    if (e.statusCode == 401 && !checkedPhoneForAuth) {
                        checkedPhoneForAuth = true
                        runCatching { controller.checkPhoneForConfig() }
                        delay(300L)
                        continue
                    }
                    if (e.statusCode == 401) {
                        mode = CameraFeedMode.ERROR
                        errorMessage = e.detail ?: context.getString(R.string.camera_no_permission)
                        canRetry = true
                        return@repeatOnLifecycle
                    }
                    if (mjpegAttempts == 1) {
                        delay(MJPEG_RETRY_DELAY_MS)
                    } else {
                        enterSnapshotFallback = true
                    }
                } catch (_: Throwable) {
                    if (!currentCoroutineContext().isActive) throw CancellationException()
                    if (mjpegAttempts == 1) {
                        delay(MJPEG_RETRY_DELAY_MS)
                    } else {
                        enterSnapshotFallback = true
                    }
                }
            }

            // Phase 2: periodic JPEG snapshots if MJPEG is unavailable or refused.
            while (currentCoroutineContext().isActive && enterSnapshotFallback) {
                try {
                    val bytes = source.fetchCameraSnapshot(printerId)
                    decodeAndApply(bytes, CameraFeedMode.SNAPSHOT, throttle = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: WearHttpException) {
                    if (e.statusCode == 403) {
                        mode = CameraFeedMode.ERROR
                        errorMessage = e.detail ?: context.getString(R.string.camera_no_permission)
                        canRetry = false
                        return@repeatOnLifecycle
                    }
                    if (frame == null) {
                        mode = CameraFeedMode.ERROR
                        errorMessage = e.detail ?: context.getString(R.string.camera_error)
                        canRetry = true
                        return@repeatOnLifecycle
                    }
                } catch (_: Throwable) {
                    if (!currentCoroutineContext().isActive) throw CancellationException()
                    if (frame == null) {
                        mode = CameraFeedMode.ERROR
                        errorMessage = context.getString(R.string.camera_error)
                        canRetry = true
                        return@repeatOnLifecycle
                    }
                }
                delay(SNAPSHOT_INTERVAL_MS)
            }
        }
    }

    ScreenScaffold(timeText = {}) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onSizeChanged { containerSize = it }
                .onRotaryScrollEvent { ev ->
                    if (frame != null || (isDemo && isConnected)) {
                        val factor = (1f + ev.verticalScrollPixels * 0.0015f).coerceIn(0.6f, 1.6f)
                        val next = (scale * factor).coerceIn(1f, MAX_ZOOM)
                        scale = next
                        offset = if (next <= 1.02f) Offset.Zero else clampOffset(offset, next, containerSize)
                    }
                    true
                }
                .focusRequester(focusRequester)
                .focusable()
                .pointerInput(printerId) {
                    detectTapGestures(
                        onTap = {
                            showHud = !showHud
                            if (showHud) hudNonce++
                        },
                        onDoubleTap = { tap ->
                            if (frame == null && !(isDemo && isConnected)) return@detectTapGestures
                            if (scale > 1.2f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                val next = DOUBLE_TAP_ZOOM
                                val center = Offset(containerSize.width / 2f, containerSize.height / 2f)
                                val delta = (center - tap) * (next - 1f)
                                scale = next
                                offset = clampOffset(delta, next, containerSize)
                            }
                        },
                    )
                }
                .pointerInput(printerId) {
                    // Only consume single-finger pan while zoomed so Wear OS swipe-to-dismiss
                    // continues to work smoothly at 1x scale.
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.count { it.pressed }
                            if (pressed >= 2 || scale > 1.02f) {
                                val zoomChange = if (pressed >= 2) event.calculateZoom() else 1f
                                val panChange = event.calculatePan()
                                if (zoomChange != 1f || panChange != Offset.Zero) {
                                    val next = (scale * zoomChange).coerceIn(1f, MAX_ZOOM)
                                    scale = next
                                    offset = if (next <= 1.02f) {
                                        Offset.Zero
                                    } else {
                                        clampOffset(offset + panChange, next, containerSize)
                                    }
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val currentFrame = frame
            when {
                isDemo && isConnected -> DemoCameraBackdrop(
                    printerName = displayName,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
                currentFrame != null -> Image(
                    bitmap = currentFrame,
                    contentDescription = displayName,
                    contentScale = if (cropToFill) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
                mode == CameraFeedMode.CONNECTING -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) {
                    CircularProgressIndicator()
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.camera_connecting),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                else -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VideocamOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = errorMessage ?: stringResource(R.string.camera_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (canRetry) {
                        Spacer(modifier = Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = {
                                mode = CameraFeedMode.CONNECTING
                                errorMessage = null
                                refreshNonce++
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.retry),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            icon = {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                            },
                        )
                    }
                }
            }

            // Top HUD: printer name + live/snapshot indicator.
            AnimatedVisibility(
                visible = showHud && (currentFrame != null || (isDemo && isConnected)),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent),
                            ),
                        )
                        .padding(top = 14.dp, bottom = 14.dp, start = 28.dp, end = 28.dp),
                ) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    CameraModeBadge(mode = mode)
                }
            }

            // Bottom HUD: fit/fill toggle, optional HA select picker, and refresh (restarts MJPEG).
            val hasFrame = currentFrame != null || (isDemo && isConnected)
            val hasSelects = !isDemo && haSelects.isNotEmpty()
            AnimatedVisibility(
                visible = showSelectPicker || (showHud && (hasFrame || hasSelects)) || (!hasFrame && hasSelects && mode == CameraFeedMode.ERROR),
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                            ),
                        )
                        .padding(top = 12.dp, bottom = 14.dp),
                ) {
                    val btnColors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.65f),
                        contentColor = Color.White,
                    )
                    if (hasFrame) {
                        FilledTonalIconButton(
                            onClick = {
                                cropToFill = !cropToFill
                                scale = 1f
                                offset = Offset.Zero
                                hudNonce++
                            },
                            colors = btnColors,
                            modifier = Modifier.size(IconButtonDefaults.SmallButtonSize),
                        ) {
                            Icon(
                                imageVector = if (cropToFill) Icons.Rounded.FitScreen else Icons.Rounded.CropFree,
                                contentDescription = stringResource(
                                    if (cropToFill) R.string.camera_fit else R.string.camera_fill,
                                ),
                                modifier = Modifier.size(IconButtonDefaults.SmallIconSize),
                            )
                        }
                    }
                    if (hasSelects) {
                        FilledTonalIconButton(
                            onClick = {
                                activeSelectId = haSelects.singleOrNull()?.id
                                showSelectPicker = true
                                hudNonce++
                            },
                            enabled = pendingSelectId == null,
                            colors = btnColors,
                            modifier = Modifier.size(IconButtonDefaults.SmallButtonSize),
                        ) {
                            if (pendingSelectId != null) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(IconButtonDefaults.SmallIconSize),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = stringResource(R.string.camera_controls),
                                    modifier = Modifier.size(IconButtonDefaults.SmallIconSize),
                                )
                            }
                        }
                    }
                    if (hasFrame && !isDemo) {
                        FilledTonalIconButton(
                            onClick = {
                                mode = CameraFeedMode.CONNECTING
                                refreshNonce++
                                hudNonce++
                            },
                            colors = btnColors,
                            modifier = Modifier.size(IconButtonDefaults.SmallButtonSize),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.wear_refresh),
                                modifier = Modifier.size(IconButtonDefaults.SmallIconSize),
                            )
                        }
                    }
                }
            }
        }
    }

    val transformationSpec = rememberTransformationSpec()
    val focusedSelect = activeSelectId?.let { id -> haSelects.firstOrNull { it.id == id } }
        ?: haSelects.singleOrNull()
    AlertDialog(
        visible = showSelectPicker && haSelects.isNotEmpty(),
        onDismissRequest = {
            showSelectPicker = false
            activeSelectId = null
        },
        transformationSpec = transformationSpec,
        title = {
            Text(
                text = focusedSelect?.name ?: stringResource(R.string.camera_controls),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = if (focusedSelect != null && (!focusedSelect.reachable || focusedSelect.options.isEmpty())) {
            {
                Text(
                    text = stringResource(R.string.camera_select_unavailable),
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            null
        },
        edgeButton = {
            AlertDialogDefaults.EdgeButton(
                onClick = {
                    if (focusedSelect != null && haSelects.size > 1) {
                        activeSelectId = null
                    } else {
                        showSelectPicker = false
                        activeSelectId = null
                    }
                },
            )
        },
    ) {
        if (focusedSelect != null) {
            items(focusedSelect.options.size) { index ->
                val option = focusedSelect.options[index]
                RadioButton(
                    selected = focusedSelect.activeOption == option,
                    enabled = focusedSelect.reachable && pendingSelectId == null,
                    onSelect = { chooseHaSelectOption(focusedSelect, option) },
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    label = {
                        Text(
                            text = option,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        } else {
            items(haSelects.size) { index ->
                val item = haSelects[index]
                val subtitle = when {
                    !item.reachable -> stringResource(R.string.camera_select_unavailable)
                    item.activeOption != null -> item.activeOption
                    else -> item.state
                }
                FilledTonalButton(
                    onClick = { activeSelectId = item.id },
                    enabled = item.reachable && item.options.isNotEmpty() && pendingSelectId == null,
                    transformation = SurfaceTransformation(transformationSpec),
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, transformationSpec),
                    label = {
                        Text(
                            text = item.name,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    secondaryLabel = subtitle?.let { sub ->
                        {
                            Text(
                                text = sub,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun CameraModeBadge(mode: CameraFeedMode) {
    val dotColor = when (mode) {
        CameraFeedMode.LIVE -> MaterialTheme.colorScheme.primary
        CameraFeedMode.SNAPSHOT -> WearStatusColors.paused
        CameraFeedMode.CONNECTING -> MaterialTheme.colorScheme.onSurfaceVariant
        CameraFeedMode.ERROR -> MaterialTheme.colorScheme.error
    }
    val label = when (mode) {
        CameraFeedMode.LIVE -> stringResource(R.string.camera_live)
        CameraFeedMode.SNAPSHOT -> stringResource(R.string.camera_snapshot)
        CameraFeedMode.CONNECTING -> "…"
        CameraFeedMode.ERROR -> "!"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            maxLines = 1,
        )
    }
}

@Composable
private fun DemoCameraBackdrop(
    printerName: String,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    Box(
        modifier = modifier.background(Color(0xFF0B1218)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 28.dp.toPx()
            var x = 0f
            while (x <= size.width) {
                drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y <= size.height) {
                drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.Videocam,
                contentDescription = printerName,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Demo · $printerName",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun clampOffset(offset: Offset, scale: Float, size: IntSize): Offset {
    if (size.width <= 0 || size.height <= 0 || scale <= 1f) return Offset.Zero
    val maxX = ((scale - 1f) * size.width) / 2f
    val maxY = ((scale - 1f) * size.height) / 2f
    return Offset(
        x = offset.x.coerceIn(-maxX, maxX),
        y = offset.y.coerceIn(-maxY, maxY),
    )
}

private fun decodeDownsampledBitmap(bytes: ByteArray, maxDimensionPx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val w = bounds.outWidth
    val h = bounds.outHeight
    if (w <= 0 || h <= 0) return null
    var sample = 1
    val target = maxDimensionPx.coerceAtLeast(128)
    while ((w / (sample * 2)) >= target && (h / (sample * 2)) >= target) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}
