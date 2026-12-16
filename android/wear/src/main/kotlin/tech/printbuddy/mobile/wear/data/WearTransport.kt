package tech.printbuddy.mobile.wear.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap

enum class WearTransportMode { RELAY, REST }

interface WearTransport {
    suspend fun getFleet(): WearFleet
    suspend fun getServerVersion(): String?
    suspend fun pause(printerId: Int)
    suspend fun resume(printerId: Int)
    suspend fun stop(printerId: Int)
    suspend fun clearPlate(printerId: Int)
    suspend fun startNext(printerId: Int)
    suspend fun clearHmsErrors(printerId: Int)
    suspend fun executeHmsAction(
        printerId: Int,
        printError: String,
        action: String,
        jobId: String? = null,
    )

    suspend fun getPlug(printerId: Int): SmartPlugReading?
    suspend fun setPlug(printerId: Int, plugId: Int, on: Boolean)
    suspend fun queueCall(op: WearQueueOp, args: Map<String, Any?> = emptyMap()): Map<String, Any?>
    fun reloadCredentials() {}
    fun close() {}
}

/**
 * Relay over the Wear Data Layer (`MessageClient`). Supports `WearRpcAck` v2
 * wake-deadline extension (never shortening an already-extended deadline).
 */
class RelayTransport(
    private val bridge: WearMessageBridge,
    private val timeoutMs: Long = WEAR_RELAY_TIMEOUT_MS,
    private val wakeTimeoutMs: Long = WEAR_WAKE_TIMEOUT_MS,
    private val channelTimeoutMs: Long = WEAR_CHANNEL_TIMEOUT_MS,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : WearTransport {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pending = ConcurrentHashMap<String, PendingCall>()
    private val listenLock = Mutex()
    private var listenerJob: Job? = null

    @Volatile
    private var closed = false

    private inner class PendingCall {
        val deferred = CompletableDeferred<WearRpcResponse>()
        private var expiryMs = 0L
        private var timerJob: Job? = null

        @Synchronized
        fun arm(durationMs: Long) {
            if (deferred.isCompleted) return
            val target = nowMs() + durationMs
            // Never shorten: an ack arriving before send returns must keep the wake deadline.
            if (expiryMs > 0L && target <= expiryMs) return
            expiryMs = target
            timerJob?.cancel()
            timerJob = scope.launch {
                delay(durationMs)
                if (!deferred.isCompleted) {
                    deferred.completeExceptionally(WearRelayTimeout())
                }
            }
        }

        @Synchronized
        fun complete(response: WearRpcResponse) {
            timerJob?.cancel()
            deferred.complete(response)
        }

        @Synchronized
        fun fail(error: Throwable) {
            timerJob?.cancel()
            deferred.completeExceptionally(error)
        }

        @Synchronized
        fun dispose() {
            timerJob?.cancel()
        }
    }

    private suspend fun ensureListening() {
        if (closed || listenerJob != null) return
        listenLock.withLock {
            if (closed || listenerJob != null) return
            // UNDISPATCHED so collection attaches to bridge.messages before the
            // first RPC is transmitted and cannot miss an immediate reply or ack.
            listenerJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                bridge.messages.collect { map ->
                    val ack = WearRpcAck.decode(map)
                    if (ack != null) {
                        pending[ack.id]?.arm(wakeTimeoutMs)
                        return@collect
                    }
                    val res = WearRpcResponse.decode(map) ?: return@collect
                    pending.remove(res.id)?.complete(res)
                }
            }
        }
    }

    private suspend fun call(
        action: WearRpcAction,
        printerId: Int? = null,
        printError: String? = null,
        hmsAction: String? = null,
        jobId: String? = null,
        plugId: Int? = null,
        args: Map<String, Any?>? = null,
        replyTimeoutMs: Long = timeoutMs,
    ): Map<String, Any?>? {
        ensureListening()
        val reachable = try {
            withTimeout(channelTimeoutMs) { bridge.isReachable() }
        } catch (_: TimeoutCancellationException) {
            false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (!reachable || closed) throw WearRelayUnreachable()

        val req = WearRpcRequest.create(
            action = action,
            printerId = printerId,
            printError = printError,
            hmsAction = hmsAction,
            jobId = jobId,
            plugId = plugId,
            args = args,
        )
        val entry = PendingCall()
        pending[req.id] = entry
        try {
            withTimeout(channelTimeoutMs) { bridge.sendMessage(req.encode()) }
        } catch (_: TimeoutCancellationException) {
            pending.remove(req.id)
            entry.dispose()
            // Ambiguous: the send may still have reached the phone.
            throw WearRelayTimeout()
        } catch (e: WearRelayUnreachable) {
            pending.remove(req.id)
            entry.dispose()
            throw e
        } catch (e: CancellationException) {
            pending.remove(req.id)
            entry.dispose()
            throw e
        } catch (_: Exception) {
            pending.remove(req.id)
            entry.dispose()
            throw WearRelayUnreachable()
        }

        entry.arm(replyTimeoutMs)
        val response = try {
            entry.deferred.await()
        } finally {
            entry.dispose()
            pending.remove(req.id)
        }
        if (!response.ok) {
            val code = response.error ?: "unknown"
            if (code == "phone-unconfigured") throw WearRelayUnreachable()
            if (code == "empty-queue") throw EmptyQueueException()
            throw WearRelayRemoteError(code, response.reason)
        }
        return response.data
    }

    override suspend fun getFleet(): WearFleet =
        WearFleet.fromMap(call(WearRpcAction.GET_FLEET))

    override suspend fun getServerVersion(): String? =
        call(WearRpcAction.GET_SERVER_VERSION)?.get("version").asNonBlankString()

    override suspend fun pause(printerId: Int) {
        call(WearRpcAction.PAUSE, printerId = printerId)
    }

    override suspend fun resume(printerId: Int) {
        call(WearRpcAction.RESUME, printerId = printerId)
    }

    override suspend fun stop(printerId: Int) {
        call(WearRpcAction.STOP, printerId = printerId)
    }

    override suspend fun clearPlate(printerId: Int) {
        call(WearRpcAction.CLEAR_PLATE, printerId = printerId)
    }

    override suspend fun startNext(printerId: Int) {
        call(WearRpcAction.START_NEXT, printerId = printerId)
    }

    override suspend fun clearHmsErrors(printerId: Int) {
        call(WearRpcAction.HMS_CLEAR, printerId = printerId)
    }

    override suspend fun executeHmsAction(
        printerId: Int,
        printError: String,
        action: String,
        jobId: String?,
    ) {
        call(
            action = WearRpcAction.HMS_ACTION,
            printerId = printerId,
            printError = printError,
            hmsAction = action,
            jobId = jobId,
        )
    }

    override suspend fun getPlug(printerId: Int): SmartPlugReading? =
        SmartPlugReading.fromMap(
            call(WearRpcAction.GET_PLUG, printerId = printerId, replyTimeoutMs = WEAR_PLUG_TIMEOUT_MS),
        )

    override suspend fun setPlug(printerId: Int, plugId: Int, on: Boolean) {
        call(
            action = if (on) WearRpcAction.PLUG_ON else WearRpcAction.PLUG_OFF,
            printerId = printerId,
            plugId = plugId,
            replyTimeoutMs = WEAR_PLUG_TIMEOUT_MS,
        )
    }

    override suspend fun queueCall(op: WearQueueOp, args: Map<String, Any?>): Map<String, Any?> {
        val fullArgs = HashMap<String, Any?>(args.size + 1).apply {
            putAll(args)
            put("op", op.wireName)
        }
        return call(op.rpcAction(), args = fullArgs, replyTimeoutMs = WEAR_QUEUE_TIMEOUT_MS)
            ?: emptyMap()
    }

    override fun close() {
        closed = true
        listenerJob?.cancel()
        listenerJob = null
        val snapshot = pending.values.toList()
        pending.clear()
        for (entry in snapshot) {
            entry.fail(WearRelayTimeout())
        }
        scope.cancel()
    }
}

/**
 * Relay-first transport with optional REST fallback matching `HybridWearTransport`
 * in `lib/wear/wear_transport.dart`.
 */
class HybridWearTransport(
    private val relay: WearTransport?,
    private val rest: WearTransport?,
) : WearTransport {
    init {
        require(relay != null || rest != null) { "At least one transport is required" }
    }

    @Volatile
    var lastMode: WearTransportMode? = null
        private set

    private suspend fun <T> attempt(
        action: WearRpcAction,
        block: suspend (WearTransport) -> T,
    ): Pair<T, WearTransportMode> {
        val r = relay
        if (r == null) {
            val res = block(rest!!)
            lastMode = WearTransportMode.REST
            return res to WearTransportMode.REST
        }
        return try {
            val res = block(r)
            lastMode = WearTransportMode.RELAY
            res to WearTransportMode.RELAY
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val canFallback = e is WearRelayUnreachable ||
                (action.mayRepeatOverRest && e is WearRelayTimeout)
            val fallback = rest
            if (!canFallback || fallback == null) throw e
            val res = block(fallback)
            lastMode = WearTransportMode.REST
            res to WearTransportMode.REST
        }
    }

    override suspend fun getFleet(): WearFleet = attempt(WearRpcAction.GET_FLEET) { it.getFleet() }.first

    override suspend fun getServerVersion(): String? {
        val (result, servedBy) = attempt(WearRpcAction.GET_SERVER_VERSION) { it.getServerVersion() }
        val fallback = rest
        if (result != null || fallback == null || servedBy == WearTransportMode.REST) return result
        return try {
            fallback.getServerVersion()
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun pause(printerId: Int) {
        attempt(WearRpcAction.PAUSE) { it.pause(printerId) }
    }

    override suspend fun resume(printerId: Int) {
        attempt(WearRpcAction.RESUME) { it.resume(printerId) }
    }

    override suspend fun stop(printerId: Int) {
        attempt(WearRpcAction.STOP) { it.stop(printerId) }
    }

    override suspend fun clearPlate(printerId: Int) {
        attempt(WearRpcAction.CLEAR_PLATE) { it.clearPlate(printerId) }
    }

    override suspend fun startNext(printerId: Int) {
        attempt(WearRpcAction.START_NEXT) { it.startNext(printerId) }
    }

    override suspend fun clearHmsErrors(printerId: Int) {
        attempt(WearRpcAction.HMS_CLEAR) { it.clearHmsErrors(printerId) }
    }

    override suspend fun executeHmsAction(
        printerId: Int,
        printError: String,
        action: String,
        jobId: String?,
    ) {
        attempt(WearRpcAction.HMS_ACTION) { it.executeHmsAction(printerId, printError, action, jobId) }
    }

    override suspend fun getPlug(printerId: Int): SmartPlugReading? =
        attempt(WearRpcAction.GET_PLUG) { it.getPlug(printerId) }.first

    override suspend fun setPlug(printerId: Int, plugId: Int, on: Boolean) {
        attempt(if (on) WearRpcAction.PLUG_ON else WearRpcAction.PLUG_OFF) {
            it.setPlug(printerId, plugId, on)
        }
    }

    override suspend fun queueCall(op: WearQueueOp, args: Map<String, Any?>): Map<String, Any?> =
        attempt(op.rpcAction()) { it.queueCall(op, args) }.first

    override fun reloadCredentials() {
        rest?.reloadCredentials()
    }

    override fun close() {
        relay?.close()
        rest?.close()
    }
}

/** In-memory offline demo transport (Play WO-P6 one-tap review flow). */
class DemoTransport : WearTransport {
    private var x1cState = "RUNNING"
    private var x1cPlugOn = true
    private var p1sPlateClear = true

    override suspend fun getFleet(): WearFleet = WearFleet(
        printers = listOf(
            PrinterWithStatus(
                printer = Printer(id = 1, name = "X1 Carbon", model = "X1C"),
                status = PrinterStatus(
                    id = 1,
                    name = "X1 Carbon",
                    connected = true,
                    state = x1cState,
                    currentPrint = if (x1cState == "RUNNING" || x1cState == "PAUSE") "Gridfinity_Bin_2x3.3mf" else null,
                    progress = if (x1cState == "RUNNING" || x1cState == "PAUSE") 64.0 else 100.0,
                    remainingTime = if (x1cState == "RUNNING" || x1cState == "PAUSE") 42 else 0,
                    layerNum = 128,
                    totalLayers = 200,
                ),
            ),
            PrinterWithStatus(
                printer = Printer(id = 2, name = "P1S", model = "P1S", requirePlateClear = true),
                status = PrinterStatus(
                    id = 2,
                    name = "P1S",
                    connected = true,
                    state = if (p1sPlateClear) "FINISH" else "IDLE",
                    awaitingPlateClear = p1sPlateClear,
                ),
            ),
        ),
        queuePending = 2,
        plateGate = true,
    )

    override suspend fun getServerVersion(): String = "Demo"

    override suspend fun pause(printerId: Int) {
        if (printerId == 1) x1cState = "PAUSE"
    }

    override suspend fun resume(printerId: Int) {
        if (printerId == 1) x1cState = "RUNNING"
    }

    override suspend fun stop(printerId: Int) {
        if (printerId == 1) x1cState = "IDLE"
    }

    override suspend fun clearPlate(printerId: Int) {
        if (printerId == 2) p1sPlateClear = false
    }

    override suspend fun startNext(printerId: Int) {
        if (printerId == 1) x1cState = "RUNNING"
    }

    override suspend fun clearHmsErrors(printerId: Int) = Unit

    override suspend fun executeHmsAction(
        printerId: Int,
        printError: String,
        action: String,
        jobId: String?,
    ) = Unit

    override suspend fun getPlug(printerId: Int): SmartPlugReading? = if (printerId == 1) {
        SmartPlugReading(
            plug = SmartPlug(id = 10, name = "X1C Outlet", plugType = "homeassistant", printerId = 1, lastState = "ON"),
            status = SmartPlugStatus(state = if (x1cPlugOn) "ON" else "OFF", reachable = true, powerW = if (x1cPlugOn) 118.0 else 0.0),
        )
    } else null

    override suspend fun setPlug(printerId: Int, plugId: Int, on: Boolean) {
        if (plugId == 10) x1cPlugOn = on
    }

    override suspend fun queueCall(op: WearQueueOp, args: Map<String, Any?>): Map<String, Any?> = when (op) {
        WearQueueOp.LIST -> mapOf(
            "items" to listOf(
                mapOf("id" to 101, "position" to 1, "status" to "pending", "printer_id" to 2, "printer_name" to "P1S", "archive_name" to "Cable_Clip_x4", "print_time_seconds" to 1800),
                mapOf("id" to 102, "position" to 2, "status" to "pending", "target_model" to "X1C", "archive_name" to "Spool_Desiccant_Pod", "print_time_seconds" to 5400),
            ),
            "startable" to listOf(101, 102),
            "claims" to emptyList<Int>(),
            "mayDuplicate" to true,
            "plateGate" to true,
        )
        WearQueueOp.HISTORY -> mapOf(
            "items" to listOf(
                mapOf("id" to 90, "position" to 0, "status" to "completed", "printer_name" to "P1S", "archive_name" to "Benchy_PLA"),
            ),
            "total" to 1,
            "removable" to listOf(90),
            "mayClear" to true,
        )
        else -> emptyMap()
    }
}
