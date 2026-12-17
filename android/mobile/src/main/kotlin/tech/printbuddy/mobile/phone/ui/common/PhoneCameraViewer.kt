package tech.printbuddy.mobile.phone.ui.common

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.printbuddy.mobile.R
import tech.printbuddy.mobile.phone.data.net.MjpegFrameSplitter
import java.util.concurrent.atomic.AtomicBoolean

/** HTTP status exception surfaced by camera callbacks so [PhoneCameraViewer] handles 401/403. */
class CameraHttpException(
    val statusCode: Int,
    val detail: String? = null,
) : Exception(detail ?: "HTTP $statusCode")

private enum class CameraFeedMode { CONNECTING, LIVE, SNAPSHOT, ERROR }

private const val MIN_ZOOM = 1f
private const val MAX_ZOOM = 4f
private const val DOUBLE_TAP_ZOOM = 2.5f
private const val MIN_FRAME_INTERVAL_MS = 66L
private const val MJPEG_RETRY_DELAY_MS = 1_500L
private const val SNAPSHOT_INTERVAL_MS = 5_000L
private const val AUTH_REFRESH_DELAY_MS = 300L
private const val HUD_AUTO_HIDE_MS = 4_000L
private val SNAPSHOT_BADGE_COLOR = Color(0xFFFFB300)

/**
 * Full-screen MJPEG + 5 s JPEG snapshot fallback viewer.
 *
 * [streamCamera] may emit either raw MJPEG byte chunks or pre-split JPEG frames;
 * both pass cleanly through [MjpegFrameSplitter]. Streams stop on `ON_STOP` via
 * [repeatOnLifecycle] while retaining the last decoded frame until resumed.
 */
@Composable
fun PhoneCameraViewer(
    title: String,
    streamCamera: suspend ((ByteArray) -> Unit) -> Unit,
    fetchSnapshot: suspend () -> ByteArray,
    onClose: () -> Unit,
    onAuthRefresh: (suspend () -> Unit)? = null,
    holdHudVisible: Boolean = false,
    extraControls: (@Composable (onInteract: () -> Unit) -> Unit)? = null,
    statusBanner: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val currentStream by rememberUpdatedState(streamCamera)
    val currentSnapshot by rememberUpdatedState(fetchSnapshot)
    val currentAuthRefresh by rememberUpdatedState(onAuthRefresh)

    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    var mode by remember { mutableStateOf(CameraFeedMode.CONNECTING) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var canRetry by remember { mutableStateOf(true) }
    var cropToFill by remember { mutableStateOf(false) }
    var showHud by remember { mutableStateOf(true) }
    var hudNonce by remember { mutableIntStateOf(0) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var scale by remember { mutableFloatStateOf(MIN_ZOOM) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var isResumed by remember { mutableStateOf(false) }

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

    val keepOn = isResumed && mode != CameraFeedMode.ERROR
    DisposableEffect(view, keepOn) {
        if (keepOn) view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(mode, frame) {
        if (mode == CameraFeedMode.ERROR && frame == null) {
            scale = MIN_ZOOM
            offset = Offset.Zero
            showHud = true
        }
    }

    LaunchedEffect(showHud, hudNonce, mode, holdHudVisible) {
        if (showHud && !holdHudVisible && (mode == CameraFeedMode.LIVE || mode == CameraFeedMode.SNAPSHOT)) {
            delay(HUD_AUTO_HIDE_MS)
            showHud = false
        }
    }

    LaunchedEffect(lifecycleOwner, refreshNonce) {
        val splitter = MjpegFrameSplitter()
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastDecodeMs = 0L
            var retriedAuth = false
            var mjpegAttempts = 0

            suspend fun decodeAndApply(
                bytes: ByteArray,
                nextMode: CameraFeedMode,
                throttle: Boolean,
            ) {
                val now = SystemClock.elapsedRealtime()
                if (throttle && frame != null && now - lastDecodeMs < MIN_FRAME_INTERVAL_MS) {
                    return
                }
                val maxDim = if (scale > 1.35f) 2048 else 1280
                val decoded = withContext(Dispatchers.Default) {
                    decodeDownsampledBitmap(bytes, maxDim)
                } ?: return
                lastDecodeMs = SystemClock.elapsedRealtime()
                frame = decoded.asImageBitmap()
                mode = nextMode
                errorMessage = null
            }

            // Phase 1: live MJPEG (one retry on transient drop, one auth refresh on 401).
            var enterSnapshotFallback = false
            val frameChannel = Channel<ByteArray>(capacity = Channel.CONFLATED)
            val decoderJob = launch {
                for (jpeg in frameChannel) {
                    decodeAndApply(jpeg, CameraFeedMode.LIVE, throttle = true)
                }
            }
            val receivedAnyFrame = AtomicBoolean(false)
            try {
                while (currentCoroutineContext().isActive && !enterSnapshotFallback) {
                    if (frame == null && !receivedAnyFrame.get()) mode = CameraFeedMode.CONNECTING
                    errorMessage = null
                    canRetry = true
                    mjpegAttempts++
                    splitter.reset()
                    try {
                        currentStream { chunk ->
                            splitter.feedSync(chunk) { jpeg ->
                                receivedAnyFrame.set(true)
                                frameChannel.trySend(jpeg)
                            }
                        }
                        if (mjpegAttempts == 1 && !receivedAnyFrame.get() && frame == null) {
                            delay(MJPEG_RETRY_DELAY_MS)
                        } else {
                            enterSnapshotFallback = true
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: CameraHttpException) {
                        if (e.statusCode == 403) {
                            decoderJob.cancel()
                            mode = CameraFeedMode.ERROR
                            errorMessage = e.detail ?: "No permission to view camera"
                            canRetry = false
                            return@repeatOnLifecycle
                        }
                        val refresh = currentAuthRefresh
                        if (e.statusCode == 401 && !retriedAuth && refresh != null) {
                            retriedAuth = true
                            runCatching { refresh() }
                            delay(AUTH_REFRESH_DELAY_MS)
                            continue
                        }
                        if (e.statusCode == 401) {
                            decoderJob.cancel()
                            mode = CameraFeedMode.ERROR
                            errorMessage = e.detail ?: "Authentication required"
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
            } finally {
                frameChannel.close()
                decoderJob.cancel()
            }

            // Phase 2: 5 s periodic JPEG snapshot polling when MJPEG is unavailable.
            while (currentCoroutineContext().isActive && enterSnapshotFallback) {
                try {
                    val bytes = currentSnapshot()
                    decodeAndApply(bytes, CameraFeedMode.SNAPSHOT, throttle = false)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: CameraHttpException) {
                    if (e.statusCode == 403) {
                        mode = CameraFeedMode.ERROR
                        errorMessage = e.detail ?: "No permission to view camera"
                        canRetry = false
                        return@repeatOnLifecycle
                    }
                    val refresh = currentAuthRefresh
                    if (e.statusCode == 401 && !retriedAuth && refresh != null) {
                        retriedAuth = true
                        runCatching { refresh() }
                        delay(AUTH_REFRESH_DELAY_MS)
                        continue
                    }
                    if (e.statusCode == 401) {
                        mode = CameraFeedMode.ERROR
                        errorMessage = e.detail ?: "Authentication required"
                        canRetry = true
                        return@repeatOnLifecycle
                    }
                    if (frame == null) {
                        mode = CameraFeedMode.ERROR
                        errorMessage = e.detail ?: "Camera unavailable"
                        canRetry = true
                        return@repeatOnLifecycle
                    }
                } catch (_: Throwable) {
                    if (!currentCoroutineContext().isActive) throw CancellationException()
                    if (frame == null) {
                        mode = CameraFeedMode.ERROR
                        errorMessage = "Camera unavailable"
                        canRetry = true
                        return@repeatOnLifecycle
                    }
                }
                delay(SNAPSHOT_INTERVAL_MS)
            }
        }
    }

    val currentFrame = frame
    val topBarVisible = showHud || holdHudVisible || currentFrame == null
    val bottomBarVisible = (currentFrame != null && (showHud || holdHudVisible)) ||
        (extraControls != null && (showHud || holdHudVisible || currentFrame == null))

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { newSize ->
                containerSize = newSize
                if (scale > MIN_ZOOM) {
                    offset = clampOffset(offset, scale, newSize)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        showHud = !showHud
                        if (showHud) hudNonce++
                    },
                    onDoubleTap = { tap ->
                        if (frame == null) return@detectTapGestures
                        if (scale > 1.2f) {
                            scale = MIN_ZOOM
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
            .pointerInput(Unit) {
                // Consume single-finger pan only while zoomed so system edge-back stays unobstructed at 1x.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2 || scale > 1.02f) {
                            val zoomChange = if (pressed >= 2) event.calculateZoom() else 1f
                            val panChange = event.calculatePan()
                            if (zoomChange != 1f || panChange != Offset.Zero) {
                                val next = (scale * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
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
        when {
            currentFrame != null -> Image(
                bitmap = currentFrame,
                contentDescription = title,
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
                modifier = Modifier.padding(24.dp),
            ) {
                CircularProgressIndicator(color = Color.White)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Connecting to camera…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.8f),
                    textAlign = TextAlign.Center,
                )
            }
            else -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.VideocamOff,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.72f),
                    modifier = Modifier.size(40.dp),
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = errorMessage ?: "Camera unavailable",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
                if (canRetry) {
                    Spacer(modifier = Modifier.height(16.dp))
                    FilledTonalButton(
                        onClick = {
                            mode = CameraFeedMode.CONNECTING
                            errorMessage = null
                            refreshNonce++
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.IconSize),
                        )
                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                        Text(text = stringResource(R.string.action_retry))
                    }
                }
            }
        }

        // Top overlay scrim: back arrow, printer title, and LIVE/SNAP badge.
        AnimatedVisibility(
            visible = topBarVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.76f), Color.Transparent),
                        ),
                    )
                    .statusBarsPadding()
                    .displayCutoutPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_close),
                        tint = Color.White,
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp),
                )
                if (mode == CameraFeedMode.LIVE || mode == CameraFeedMode.SNAPSHOT) {
                    CameraModeBadge(mode = mode)
                    Spacer(modifier = Modifier.width(8.dp))
                }
            }
        }

        // Bottom overlay scrim: optional feedback banner, extra controls (e.g. HA selects),
        // and Fit/Fill + Refresh buttons when a frame is visible.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            if (statusBanner != null) {
                Box(
                    modifier = Modifier
                        .then(if (!bottomBarVisible) Modifier.navigationBarsPadding() else Modifier)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    statusBanner()
                }
            }
            AnimatedVisibility(
                visible = bottomBarVisible,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.76f)),
                            ),
                        )
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                ) {
                    extraControls?.invoke {
                        showHud = true
                        hudNonce++
                    }
                    if (currentFrame != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val buttonColors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.65f),
                                contentColor = Color.White,
                            )
                            FilledTonalButton(
                                onClick = {
                                    cropToFill = !cropToFill
                                    scale = MIN_ZOOM
                                    offset = Offset.Zero
                                    hudNonce++
                                },
                                colors = buttonColors,
                            ) {
                                Icon(
                                    imageVector = if (cropToFill) Icons.Rounded.FitScreen else Icons.Rounded.CropFree,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                Text(text = if (cropToFill) "Fit" else "Fill")
                            }
                            FilledTonalButton(
                                onClick = {
                                    mode = CameraFeedMode.CONNECTING
                                    refreshNonce++
                                    hudNonce++
                                },
                                colors = buttonColors,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(ButtonDefaults.IconSize),
                                )
                                Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
                                Text(text = "Refresh")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraModeBadge(mode: CameraFeedMode) {
    val isLive = mode == CameraFeedMode.LIVE
    val dotColor = if (isLive) MaterialTheme.colorScheme.primary else SNAPSHOT_BADGE_COLOR
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.62f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = if (isLive) "LIVE" else "SNAP",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
        )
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
