package tech.printbuddy.mobile.phone.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import tech.printbuddy.mobile.phone.data.model.PrinterStatus
import tech.printbuddy.mobile.phone.data.model.asIntOrNull
import tech.printbuddy.mobile.phone.data.model.asNonBlankString
import tech.printbuddy.mobile.phone.data.model.asStringMap
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.model.toMap
import tech.printbuddy.mobile.phone.data.store.AuthMode
import java.io.Closeable
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToLong
import kotlin.random.Random

/** Lifecycle state of [PrintbuddyWsClient]. */
enum class WsConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    WAITING_RETRY,
}

/**
 * Parsed non-control frame emitted by Printbuddy's `/api/v1/ws` endpoint.
 * Unknown or dropped-feature frames are ignored cleanly without throwing.
 */
sealed interface WsEvent {
    data class PrinterStatusUpdated(
        val printerId: Int,
        val status: PrinterStatus,
    ) : WsEvent

    /** Camera detection paused a print because objects remained on the plate. */
    data class PlateNotEmpty(
        val printerId: Int,
        val printerName: String? = null,
        val message: String? = null,
    ) : WsEvent

    data class PrintStarted(val printerId: Int) : WsEvent

    /** User-initiated stops arrive as `print_complete` with `FAILED` status. */
    data class PrintCompleted(
        val printerId: Int,
        val status: String? = null,
        val printName: String? = null,
    ) : WsEvent

    /** Emitted when an archive gains metadata or an asynchronous finish photo. */
    data class ArchiveUpdated(
        val archiveId: Int,
        val photoAdded: String? = null,
    ) : WsEvent

    data class PrintConfirmRequest(
        val printerId: Int,
        val archiveId: Int,
        val printName: String? = null,
    ) : WsEvent

    /** Covers `inventory_changed`, `spool_assignment_changed`, and `spool_usage_logged`. */
    data object InventoryChanged : WsEvent
}

/**
 * Multiplexed WebSocket client for `/api/v1/ws`.
 *
 * - Authenticates with `?token=` minted via [PrintbuddyApiClient.wsToken] plus
 *   standard auth headers and Cloudflare Access edge headers on `wss://`.
 *   Transient mint failures retry with backoff instead of falling back to
 *   header-only (only a latched `404`/`405` omits `?token=`).
 * - Sends `{"type":"ping"}` every 25 s, forces reconnect after 60 s without any
 *   received frame, and resets jittered exponential backoff only after 30 s
 *   continuously connected.
 * - Uses a monotonic generation counter so callbacks from abandoned sockets are
 *   ignored, and checks exact HTTP `401`/`403` handshake status codes (never
 *   substring-matching error messages).
 * - Strips `access_code`, `auth_token`, and `external_camera_url` before passing
 *   raw WS maps into [PrinterStatus.fromMap].
 */
class PrintbuddyWsClient private constructor(
    private val api: PrintbuddyApiClient,
    private val scope: CoroutineScope,
    private val ownsScope: Boolean,
    private val heartbeatIntervalMs: Long,
    private val idleTimeoutMs: Long,
    private val stableThresholdMs: Long,
    private val backoffDelaysMs: LongArray,
    private val jitterFraction: Double,
) : Closeable {

    constructor(
        api: PrintbuddyApiClient,
        scope: CoroutineScope? = null,
        heartbeatIntervalMs: Long = DEFAULT_HEARTBEAT_INTERVAL_MS,
        idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
        stableThresholdMs: Long = DEFAULT_STABLE_THRESHOLD_MS,
        backoffDelaysMs: LongArray = DEFAULT_BACKOFF_DELAYS_MS,
    ) : this(
        api = api,
        scope = scope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ownsScope = scope == null,
        heartbeatIntervalMs = heartbeatIntervalMs,
        idleTimeoutMs = idleTimeoutMs,
        stableThresholdMs = stableThresholdMs,
        backoffDelaysMs = if (backoffDelaysMs.isEmpty()) DEFAULT_BACKOFF_DELAYS_MS else backoffDelaysMs,
        jitterFraction = DEFAULT_JITTER_FRACTION,
    )

    private val stateLock = Any()
    private val generation = AtomicLong(0L)

    private var running: Boolean = false
    private var closed: Boolean = false
    private var activeSocket: WebSocket? = null
    private var connectJob: Job? = null
    private var retryJob: Job? = null
    private var heartbeatJob: Job? = null
    private var watchdogJob: Job? = null
    private var stableJob: Job? = null
    private var backoffAttempt: Int = 0
    private var wsTokenRetried: Boolean = false
    private var authRefreshGen: Long? = null
    private var lastAuthRefreshAttemptMs: Long = 0L

    private val _statuses = MutableStateFlow<Map<Int, PrinterStatus>>(emptyMap())
    val statuses: StateFlow<Map<Int, PrinterStatus>> = _statuses.asStateFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _connectionState = MutableStateFlow(WsConnectionState.DISCONNECTED)
    val connectionState: StateFlow<WsConnectionState> = _connectionState.asStateFlow()

    private val _events = MutableSharedFlow<WsEvent>(
        replay = 0,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val events: SharedFlow<WsEvent> = _events.asSharedFlow()

    /** Idempotent. Opens the WebSocket and begins reconnecting on drops. */
    fun start() {
        val gen = synchronized(stateLock) {
            if (closed || running) return
            running = true
            backoffAttempt = 0
            wsTokenRetried = false
            authRefreshGen = null
            lastAuthRefreshAttemptMs = 0L
            generation.incrementAndGet()
        }
        launchConnect(gen)
    }

    /** Closes any active socket and cancels pending timers and reconnects. */
    fun stop() {
        val socketToClose = synchronized(stateLock) {
            running = false
            generation.incrementAndGet()
            retryJob?.cancel()
            retryJob = null
            connectJob?.cancel()
            connectJob = null
            teardownConnectionLocked()
        }
        socketToClose?.close(CLOSE_NORMAL, "stopped")
        _connected.value = false
        _connectionState.value = WsConnectionState.DISCONNECTED
    }

    /** Drops any active connection and reconnects with freshly read credentials/TLS. */
    fun reconnect() {
        stop()
        start()
    }

    /**
     * Nudges the socket after Android reports a default-network change or recovery.
     * Cancels backoff when disconnected, and replaces half-open sockets immediately
     * when the active route switched (e.g. Wi-Fi <-> cellular) instead of waiting
     * for the idle watchdog.
     */
    fun onNetworkChanged(networkSwitched: Boolean) {
        val (genToConnect, socketToClose) = synchronized(stateLock) {
            if (!running || closed) return
            val existing = activeSocket
            if (existing == null) {
                if (connectJob?.isActive == true && !networkSwitched) return
                retryJob?.cancel()
                retryJob = null
                if (connectJob?.isActive == true) {
                    connectJob?.cancel()
                    connectJob = null
                    backoffAttempt = 0
                    wsTokenRetried = false
                    generation.incrementAndGet() to null
                } else {
                    backoffAttempt = 0
                    wsTokenRetried = false
                    generation.incrementAndGet() to null
                }
            } else if (networkSwitched) {
                val closedSocket = teardownConnectionLocked()
                retryJob?.cancel()
                retryJob = null
                backoffAttempt = 0
                wsTokenRetried = false
                generation.incrementAndGet() to closedSocket
            } else {
                return
            }
        }
        if (socketToClose != null) {
            socketToClose.cancel()
            _connected.value = false
        }
        launchConnect(genToConnect)
    }

    /**
     * Merges a REST backfill map into [statuses] via [PrinterStatus.mergedWith].
     * Pass [replaceMissing] = `true` when pruning printers removed from the roster.
     */
    fun seedStatuses(
        incoming: Map<Int, PrinterStatus>,
        replaceMissing: Boolean = false,
    ) {
        _statuses.update { current ->
            val next = if (replaceMissing) LinkedHashMap(incoming.size) else LinkedHashMap(current)
            for ((id, status) in incoming) {
                next[id] = status.mergedWith(current[id])
            }
            next
        }
    }

    /** Merges a single [PrinterStatus] update into [statuses]. */
    fun seedStatus(status: PrinterStatus) {
        _statuses.update { current ->
            val next = LinkedHashMap(current)
            next[status.id] = status.mergedWith(current[status.id])
            next
        }
    }

    /**
     * Optimistically clears `awaiting_plate_clear` for [printerId] after
     * `POST /api/v1/printers/{id}/clear-plate`, since the server omits a WS
     * broadcast when the printer has no live MQTT connection.
     */
    fun clearPlateGate(printerId: Int) {
        _statuses.update { current ->
            val existing = current[printerId] ?: return@update current
            val next = LinkedHashMap(current)
            next[printerId] = existing.plateGateCleared()
            next
        }
    }

    fun clearStatuses() {
        _statuses.value = emptyMap()
    }

    override fun close() {
        synchronized(stateLock) {
            if (closed) return
            closed = true
        }
        stop()
        if (ownsScope) {
            scope.cancel()
        }
    }

    private fun launchConnect(gen: Long) {
        synchronized(stateLock) {
            if (!isCurrentRunningLocked(gen)) return
            connectJob?.cancel()
            _connectionState.value = WsConnectionState.CONNECTING
            connectJob = scope.launch(Dispatchers.IO) {
                openConnection(gen)
            }
        }
    }

    private suspend fun openConnection(gen: Long) {
        if (!isCurrentRunning(gen)) return
        val attemptedJwt = api.activeJwt()
        val token: String? = try {
            api.wsToken()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            val isAuth = e.statusCode == 401 || e.statusCode == 403 ||
                e.code == ApiErrorCode.UNAUTHORIZED || e.code == ApiErrorCode.FORBIDDEN
            handleFailure(
                gen = gen,
                httpStatus = e.statusCode,
                isAuthError = isAuth,
                fromHandshakeWithToken = false,
                attemptedJwt = attemptedJwt,
            )
            return
        } catch (_: Throwable) {
            handleFailure(
                gen = gen,
                httpStatus = null,
                isAuthError = false,
                fromHandshakeWithToken = false,
                attemptedJwt = attemptedJwt,
            )
            return
        }

        if (!isCurrentRunning(gen)) return
        val request = try {
            api.buildWebSocketRequest(token)
        } catch (_: Throwable) {
            handleFailure(
                gen = gen,
                httpStatus = null,
                isAuthError = false,
                fromHandshakeWithToken = false,
                attemptedJwt = attemptedJwt,
            )
            return
        }

        val hadToken = !token.isNullOrEmpty()
        val listener = SocketListener(
            gen = gen,
            hadToken = hadToken,
            attemptedJwt = attemptedJwt,
        )
        // Reads api.httpClient on each attempt so refreshed CA/client-cert config applies.
        // Assign activeSocket under stateLock so an immediate onOpen/onFailure callback
        // cannot observe activeSocket == null and discard the live socket as stale.
        val wsClient = api.httpClient
        synchronized(stateLock) {
            if (!isCurrentRunningLocked(gen)) return
            activeSocket = wsClient.newWebSocket(request, listener)
        }
    }

    private inner class SocketListener(
        private val gen: Long,
        private val hadToken: Boolean,
        private val attemptedJwt: String?,
    ) : WebSocketListener() {

        override fun onOpen(webSocket: WebSocket, response: Response) {
            val ok = synchronized(stateLock) {
                if (!isCurrentRunningLocked(gen) || activeSocket !== webSocket) {
                    false
                } else {
                    startHeartbeatLocked(gen)
                    resetWatchdogLocked(gen)
                    startStableTimerLocked(gen)
                    true
                }
            }
            if (!ok) {
                webSocket.close(CLOSE_NORMAL, "stale")
                return
            }
            _connected.value = true
            _connectionState.value = WsConnectionState.CONNECTED
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            synchronized(stateLock) {
                if (!isCurrentRunningLocked(gen) || activeSocket !== webSocket) return
                resetWatchdogLocked(gen)
            }
            val event = parseEvent(text) ?: return
            when (event) {
                is WsEvent.PrinterStatusUpdated -> {
                    var mergedStatus = event.status
                    _statuses.update { current ->
                        val merged = event.status.mergedWith(current[event.printerId])
                        mergedStatus = merged
                        val next = LinkedHashMap(current)
                        next[event.printerId] = merged
                        next
                    }
                    _events.tryEmit(WsEvent.PrinterStatusUpdated(event.printerId, mergedStatus))
                }
                is WsEvent.PrintCompleted -> {
                    val terminal = terminalStateFor(event.status)
                    if (terminal != null) {
                        _statuses.update { current ->
                            val existing = current[event.printerId]
                            if (existing == null || !existing.isPrinting) {
                                current
                            } else {
                                val next = LinkedHashMap(current)
                                next[event.printerId] = existing.copy(state = terminal)
                                next
                            }
                        }
                    }
                    _events.tryEmit(event)
                }
                else -> _events.tryEmit(event)
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            synchronized(stateLock) {
                if (!isCurrentRunningLocked(gen) || activeSocket !== webSocket) return
                resetWatchdogLocked(gen)
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(CLOSE_NORMAL, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (code == CLOSE_UNAUTHORIZED) {
                handleFailure(
                    gen = gen,
                    httpStatus = 401,
                    isAuthError = true,
                    fromHandshakeWithToken = hadToken,
                    attemptedJwt = attemptedJwt,
                    expectedSocket = webSocket,
                )
            } else {
                handleDisconnect(gen, expectedSocket = webSocket)
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            val status = response?.code
            if (status != null && status in 300..399) {
                api.notifyIfCloudflareRejected(response)
            }
            val isAuth = status == 401 || status == 403
            handleFailure(
                gen = gen,
                httpStatus = status,
                isAuthError = isAuth,
                fromHandshakeWithToken = hadToken,
                attemptedJwt = attemptedJwt,
                expectedSocket = webSocket,
            )
        }
    }

    private fun handleDisconnect(gen: Long, expectedSocket: WebSocket? = null) {
        val (stale, socketToClose) = synchronized(stateLock) {
            if (gen != generation.get()) return@synchronized true to null
            if (expectedSocket != null && activeSocket != null && activeSocket !== expectedSocket) {
                return@synchronized true to null
            }
            false to teardownConnectionLocked()
        }
        if (stale) return
        socketToClose?.cancel()
        _connected.value = false
        scheduleRetry(gen)
    }

    private fun handleFailure(
        gen: Long,
        httpStatus: Int?,
        isAuthError: Boolean,
        fromHandshakeWithToken: Boolean,
        attemptedJwt: String?,
        expectedSocket: WebSocket? = null,
    ) {
        val (action, socketToClose) = synchronized(stateLock) {
            if (gen != generation.get()) return
            if (expectedSocket != null && activeSocket != null && activeSocket !== expectedSocket) {
                return
            }
            val closedSocket = teardownConnectionLocked()
            val now = System.currentTimeMillis()
            val cooldownElapsed = lastAuthRefreshAttemptMs == 0L ||
                now < lastAuthRefreshAttemptMs ||
                now - lastAuthRefreshAttemptMs >= AUTH_REFRESH_COOLDOWN_MS
            val canRetryAuthRefresh = authRefreshGen == null && cooldownElapsed
            val next = if (!running || closed) {
                FailureAction.STOP
            } else if ((httpStatus == 401 || httpStatus == 403) &&
                fromHandshakeWithToken &&
                !wsTokenRetried
            ) {
                // Starlette/uvicorn returns HTTP 403 when closing a socket with 4401 before accept().
                wsTokenRetried = true
                FailureAction.RETRY_IMMEDIATE
            } else if (isAuthError && api.authMode == AuthMode.JWT && canRetryAuthRefresh) {
                authRefreshGen = gen
                FailureAction.REFRESH_JWT
            } else {
                FailureAction.BACKOFF
            }
            next to closedSocket
        }
        socketToClose?.cancel()
        _connected.value = false
        if (isAuthError) {
            api.invalidateWsToken()
        }
        when (action) {
            FailureAction.STOP -> _connectionState.value = WsConnectionState.DISCONNECTED
            FailureAction.RETRY_IMMEDIATE -> launchConnect(gen)
            FailureAction.REFRESH_JWT -> {
                synchronized(stateLock) {
                    if (!isCurrentRunningLocked(gen)) {
                        if (authRefreshGen == gen) authRefreshGen = null
                        return
                    }
                    connectJob?.cancel()
                    val job = scope.launch(Dispatchers.IO) {
                        val refreshed = try {
                            val shouldAttempt = synchronized(stateLock) {
                                if (!isCurrentRunningLocked(gen)) {
                                    false
                                } else {
                                    lastAuthRefreshAttemptMs = System.currentTimeMillis()
                                    true
                                }
                            }
                            if (!shouldAttempt) return@launch
                            api.tryRefreshJwt(attemptedJwt)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            false
                        }
                        if (!isCurrentRunning(gen)) return@launch
                        if (refreshed) {
                            synchronized(stateLock) {
                                backoffAttempt = 0
                                wsTokenRetried = false
                            }
                            openConnection(gen)
                        } else {
                            scheduleRetry(gen)
                        }
                    }
                    job.invokeOnCompletion {
                        synchronized(stateLock) {
                            if (authRefreshGen == gen) authRefreshGen = null
                        }
                    }
                    connectJob = job
                }
            }
            FailureAction.BACKOFF -> scheduleRetry(gen)
        }
    }

    private enum class FailureAction {
        STOP,
        RETRY_IMMEDIATE,
        REFRESH_JWT,
        BACKOFF,
    }

    private fun scheduleRetry(gen: Long) {
        synchronized(stateLock) {
            if (!isCurrentRunningLocked(gen)) {
                _connectionState.value = WsConnectionState.DISCONNECTED
                return
            }
            val delayMs = nextBackoffDelayLocked()
            _connectionState.value = WsConnectionState.WAITING_RETRY
            retryJob?.cancel()
            retryJob = scope.launch(Dispatchers.IO) {
                delay(delayMs)
                if (isCurrentRunning(gen)) {
                    launchConnect(gen)
                }
            }
        }
    }

    private fun nextBackoffDelayLocked(): Long {
        val idx = backoffAttempt.coerceAtMost(backoffDelaysMs.lastIndex)
        backoffAttempt = (backoffAttempt + 1).coerceAtMost(backoffDelaysMs.lastIndex)
        val base = backoffDelaysMs[idx]
        if (jitterFraction <= 0.0 || base < 200L) return base
        val factor = Random.nextDouble(1.0 - jitterFraction, 1.0 + jitterFraction)
        return (base * factor).roundToLong().coerceAtLeast(100L)
    }

    private fun startHeartbeatLocked(gen: Long) {
        heartbeatJob?.cancel()
        if (heartbeatIntervalMs <= 0L) return
        heartbeatJob = scope.launch(Dispatchers.IO) {
            while (isCurrentRunning(gen)) {
                delay(heartbeatIntervalMs)
                val ws = synchronized(stateLock) {
                    if (isCurrentRunningLocked(gen)) activeSocket else null
                } ?: break
                try {
                    ws.send(PING_FRAME)
                } catch (_: Throwable) {
                    // Teardown/reconnect runs from onFailure/onClosed or watchdog.
                }
            }
        }
    }

    private fun resetWatchdogLocked(gen: Long) {
        watchdogJob?.cancel()
        if (idleTimeoutMs <= 0L) return
        watchdogJob = scope.launch(Dispatchers.IO) {
            delay(idleTimeoutMs)
            handleDisconnect(gen)
        }
    }

    private fun startStableTimerLocked(gen: Long) {
        stableJob?.cancel()
        if (stableThresholdMs <= 0L) return
        stableJob = scope.launch(Dispatchers.IO) {
            delay(stableThresholdMs)
            synchronized(stateLock) {
                if (isCurrentRunningLocked(gen) && activeSocket != null) {
                    backoffAttempt = 0
                    wsTokenRetried = false
                }
            }
        }
    }

    private fun teardownConnectionLocked(): WebSocket? {
        heartbeatJob?.cancel()
        heartbeatJob = null
        watchdogJob?.cancel()
        watchdogJob = null
        stableJob?.cancel()
        stableJob = null
        val ws = activeSocket
        activeSocket = null
        return ws
    }

    private fun isCurrentRunning(gen: Long): Boolean = synchronized(stateLock) {
        isCurrentRunningLocked(gen)
    }

    private fun isCurrentRunningLocked(gen: Long): Boolean =
        running && !closed && gen == generation.get()

    companion object {
        const val DEFAULT_HEARTBEAT_INTERVAL_MS = 25_000L
        const val DEFAULT_IDLE_TIMEOUT_MS = 60_000L
        const val DEFAULT_STABLE_THRESHOLD_MS = 30_000L
        val DEFAULT_BACKOFF_DELAYS_MS: LongArray = longArrayOf(
            1_000L,
            2_000L,
            5_000L,
            10_000L,
            30_000L,
        )

        private const val DEFAULT_JITTER_FRACTION = 0.15
        private const val CLOSE_NORMAL = 1000
        private const val CLOSE_UNAUTHORIZED = 4401
        private const val AUTH_REFRESH_COOLDOWN_MS = 5 * 60_000L
        private const val PING_FRAME = """{"type":"ping"}"""

        private val SECRET_KEYS = setOf(
            "access_code",
            "auth_token",
            "external_camera_url",
        )

        /**
         * Parses a single JSON text frame from `/api/v1/ws`, returning `null`
         * for `pong`, malformed JSON, incomplete payloads, and unknown or
         * dropped-feature frame types. Never throws.
         */
        fun parseEvent(raw: String): WsEvent? {
            val obj = parseJsonObjectOrNull(raw) ?: return null
            val map = try {
                obj.toMap()
            } catch (_: Exception) {
                return null
            }
            return when (map["type"].asNonBlankString()) {
                "printer_status" -> {
                    val printerId = map["printer_id"].asIntOrNull() ?: return null
                    val data = map["data"].asStringMap() ?: return null
                    val sanitized = LinkedHashMap<String, Any?>(data.size + 1)
                    sanitized["id"] = printerId
                    for ((k, v) in data) {
                        if (k !in SECRET_KEYS) {
                            sanitized[k] = stripSecrets(v)
                        }
                    }
                    val status = PrinterStatus.fromMap(sanitized, fallbackId = printerId)
                    WsEvent.PrinterStatusUpdated(printerId = status.id, status = status)
                }
                "plate_not_empty" -> {
                    val printerId = map["printer_id"].asIntOrNull() ?: return null
                    WsEvent.PlateNotEmpty(
                        printerId = printerId,
                        printerName = map["printer_name"].asNonBlankString(),
                        message = map["message"].asNonBlankString(),
                    )
                }
                "print_start" -> {
                    val printerId = map["printer_id"].asIntOrNull() ?: return null
                    WsEvent.PrintStarted(printerId)
                }
                "print_complete" -> {
                    val printerId = map["printer_id"].asIntOrNull() ?: return null
                    val data = map["data"].asStringMap()
                    WsEvent.PrintCompleted(
                        printerId = printerId,
                        status = data?.get("status").asNonBlankString(),
                        printName = data?.get("subtask_name").asNonBlankString()
                            ?: data?.get("filename").asNonBlankString(),
                    )
                }
                "archive_updated" -> {
                    val data = map["data"].asStringMap() ?: return null
                    val archiveId = data["id"].asIntOrNull() ?: return null
                    WsEvent.ArchiveUpdated(
                        archiveId = archiveId,
                        photoAdded = data["photo_added"].asNonBlankString(),
                    )
                }
                "print_confirm_request" -> {
                    val printerId = map["printer_id"].asIntOrNull() ?: return null
                    val data = map["data"].asStringMap() ?: return null
                    val archiveId = data["archive_id"].asIntOrNull() ?: return null
                    WsEvent.PrintConfirmRequest(
                        printerId = printerId,
                        archiveId = archiveId,
                        printName = data["print_name"].asNonBlankString(),
                    )
                }
                "inventory_changed",
                "spool_assignment_changed",
                "spool_usage_logged",
                -> WsEvent.InventoryChanged
                "pong" -> null
                else -> null
            }
        }

        private fun terminalStateFor(status: String?): String? =
            when (status?.trim()?.lowercase(Locale.US)) {
                "completed", "finish", "finished" -> "FINISH"
                "failed", "error" -> "FAILED"
                else -> null
            }

        private fun stripSecrets(value: Any?): Any? = when (value) {
            is Map<*, *> -> {
                val out = LinkedHashMap<String, Any?>(value.size)
                for ((k, v) in value) {
                    val key = k?.toString() ?: continue
                    if (key !in SECRET_KEYS) out[key] = stripSecrets(v)
                }
                out
            }
            is List<*> -> value.map(::stripSecrets)
            else -> value
        }
    }
}
