package tech.printbuddy.mobile.phone.wear

import tech.printbuddy.mobile.phone.data.net.WatchWireCodec

const val WEAR_RPC_VERSION = 2

/** First protocol version whose watch sender waits for a woken phone after a `waking` ack. */
const val WEAR_RPC_WAKE_AWARE_VERSION = 2
const val WEAR_RPC_ACK_WAKING = "waking"

const val WEAR_CHANNEL_TIMEOUT_MS = 2_000L
const val WEAR_RELAY_TIMEOUT_MS = 4_000L
const val WEAR_PLUG_TIMEOUT_MS = 12_000L
const val WEAR_QUEUE_TIMEOUT_MS = 15_000L
const val WEAR_WAKE_TIMEOUT_MS = 15_000L

enum class WearRpcRetry { READ, IDEMPOTENT, DESTRUCTIVE }

/** Wire action names mirroring `:wear`'s `WearRpcModels.kt` and `lib/core/watch/wear_rpc.dart`. */
enum class WearRpcAction(val wireName: String, val retry: WearRpcRetry) {
    GET_FLEET("getFleet", WearRpcRetry.READ),
    GET_SERVER_VERSION("getServerVersion", WearRpcRetry.READ),
    PAUSE("pause", WearRpcRetry.IDEMPOTENT),
    RESUME("resume", WearRpcRetry.IDEMPOTENT),
    STOP("stop", WearRpcRetry.IDEMPOTENT),
    CLEAR_PLATE("clearPlate", WearRpcRetry.IDEMPOTENT),
    START_NEXT("startNext", WearRpcRetry.DESTRUCTIVE),
    HMS_CLEAR("hmsClear", WearRpcRetry.IDEMPOTENT),
    HMS_ACTION("hmsAction", WearRpcRetry.IDEMPOTENT),
    GET_PLUG("getPlug", WearRpcRetry.READ),
    PLUG_ON("plugOn", WearRpcRetry.IDEMPOTENT),
    PLUG_OFF("plugOff", WearRpcRetry.IDEMPOTENT),
    QUEUE_READ("queueRead", WearRpcRetry.READ),
    QUEUE_WRITE("queueWrite", WearRpcRetry.IDEMPOTENT),
    QUEUE_DUPLICATE("queueDuplicate", WearRpcRetry.DESTRUCTIVE);

    /** Only reads may fall back to direct REST on the watch after a relay timeout. */
    val mayRepeatOverRest: Boolean get() = retry == WearRpcRetry.READ

    /**
     * Whether the phone may execute this action on a cold wake for a v1 watch
     * that stopped waiting before the phone booted.
     */
    val isRepeatSafe: Boolean get() = retry != WearRpcRetry.DESTRUCTIVE

    companion object {
        fun fromWire(value: String?): WearRpcAction? =
            if (value == null) null else entries.firstOrNull { it.wireName == value }
    }
}

/** Wire queue operation names mirroring `:wear`'s `WearRpcModels.kt` and `wear_queue_op.dart`. */
enum class WearQueueOp(val wireName: String) {
    LIST("list"),
    HISTORY("history"),
    MAPPING("mapping"),
    REORDER("reorder"),
    START("start"),
    SAVE_MAPPING("saveMapping"),
    CANCEL("cancel"),
    STOP("stop"),
    DELETE("delete"),
    DUPLICATE("duplicate"),
    RESUME_PRINTER("resumePrinter"),
    RESUME_MODEL("resumeModel"),
    CLEAR_HISTORY("clearHistory"),
    REREAD_AMS("rereadAms");

    val isRead: Boolean get() = this == LIST || this == HISTORY || this == MAPPING

    fun rpcAction(): WearRpcAction = when {
        isRead -> WearRpcAction.QUEUE_READ
        this == DUPLICATE -> WearRpcAction.QUEUE_DUPLICATE
        else -> WearRpcAction.QUEUE_WRITE
    }

    companion object {
        fun fromWire(value: String?): WearQueueOp? =
            if (value == null) null else entries.firstOrNull { it.wireName == value }
    }
}

private const val K_VERSION = "v"
private const val K_KIND = "kind"
private const val K_ID = "id"
private const val K_ACTION = "action"
private const val K_PRINTER_ID = "printerId"
private const val K_PRINT_ERROR = "printError"
private const val K_HMS_ACTION = "hmsAction"
private const val K_JOB_ID = "jobId"
private const val K_PLUG_ID = "plugId"
private const val K_ARGS = "args"
private const val K_OK = "ok"
private const val K_STATE = "state"
private const val K_DATA = "data"
private const val K_ERROR = "error"
private const val K_REASON = "reason"

private const val KIND_REQUEST = "req"
private const val KIND_RESPONSE = "res"
private const val KIND_ACK = "ack"

data class WearRpcRequest(
    val id: String,
    val action: WearRpcAction,
    val version: Int = WEAR_RPC_VERSION,
    val printerId: Int? = null,
    val printError: String? = null,
    val hmsAction: String? = null,
    val jobId: String? = null,
    val plugId: Int? = null,
    val args: Map<String, Any?>? = null,
) {
    /**
     * Whether a phone woken by this request may run it. A v1 watch times out
     * before a cold wake finishes, so only repeat-safe actions may execute for it.
     */
    val mayRunOnWake: Boolean
        get() = version >= WEAR_RPC_WAKE_AWARE_VERSION || action.isRepeatSafe

    /**
     * Preserves the sender's [version] rather than stamping [WEAR_RPC_VERSION]
     * so re-encoding a v1 request cannot promote it past [mayRunOnWake].
     */
    fun encode(): Map<String, Any?> = buildMap {
        put(K_VERSION, version)
        put(K_KIND, KIND_REQUEST)
        put(K_ID, id)
        put(K_ACTION, action.wireName)
        printerId?.let { put(K_PRINTER_ID, it) }
        printError?.let { put(K_PRINT_ERROR, it) }
        hmsAction?.let { put(K_HMS_ACTION, it) }
        jobId?.let { put(K_JOB_ID, it) }
        plugId?.let { put(K_PLUG_ID, it) }
        args?.let { put(K_ARGS, WatchWireCodec.deepSanitize(it)) }
    }

    companion object {
        @Suppress("UNCHECKED_CAST")
        fun decode(map: Map<*, *>): WearRpcRequest? {
            if (map[K_KIND] != KIND_REQUEST) return null
            val id = (map[K_ID] as? String)?.takeIf { it.isNotEmpty() } ?: return null
            val action = WearRpcAction.fromWire(map[K_ACTION] as? String) ?: return null
            val version = map[K_VERSION].asStrictInt() ?: 1
            val args = (map[K_ARGS] as? Map<*, *>)
                ?.let { WatchWireCodec.deepSanitize(it) as? Map<String, Any?> }
            return WearRpcRequest(
                id = id,
                action = action,
                version = version,
                printerId = map[K_PRINTER_ID].asStrictInt(),
                printError = (map[K_PRINT_ERROR] as? String)?.takeIf { it.isNotBlank() },
                hmsAction = (map[K_HMS_ACTION] as? String)?.takeIf { it.isNotBlank() },
                jobId = (map[K_JOB_ID] as? String)?.takeIf { it.isNotBlank() },
                plugId = map[K_PLUG_ID].asStrictInt(),
                args = args,
            )
        }
    }
}

data class WearRpcResponse(
    val id: String,
    val ok: Boolean,
    val data: Map<String, Any?>? = null,
    val error: String? = null,
    val reason: String? = null,
) {
    fun encode(): Map<String, Any?> = buildMap {
        put(K_VERSION, WEAR_RPC_VERSION)
        put(K_KIND, KIND_RESPONSE)
        put(K_ID, id)
        put(K_OK, ok)
        data?.let { put(K_DATA, WatchWireCodec.deepSanitize(it)) }
        error?.let { put(K_ERROR, it) }
        reason?.takeIf { it.isNotEmpty() }?.let { put(K_REASON, it) }
    }

    companion object {
        fun ok(id: String, data: Map<String, Any?>? = null): WearRpcResponse =
            WearRpcResponse(id = id, ok = true, data = data)

        fun failure(id: String, error: String, reason: String? = null): WearRpcResponse =
            WearRpcResponse(
                id = id,
                ok = false,
                error = error,
                reason = reason?.takeIf { it.isNotEmpty() },
            )

        @Suppress("UNCHECKED_CAST")
        fun decode(map: Map<*, *>): WearRpcResponse? {
            if (map[K_KIND] != KIND_RESPONSE) return null
            val id = (map[K_ID] as? String)?.takeIf { it.isNotEmpty() } ?: return null
            if (map[K_OK] == true) {
                val data = (map[K_DATA] as? Map<*, *>)
                    ?.let { WatchWireCodec.deepSanitize(it) as? Map<String, Any?> }
                return ok(id, data)
            }
            val error = (map[K_ERROR] as? String)?.takeIf { it.isNotEmpty() } ?: "unknown"
            val reason = (map[K_REASON] as? String)?.takeIf { it.isNotEmpty() }
            return failure(id, error, reason)
        }
    }
}

data class WearRpcAck(
    val id: String,
    val state: String = WEAR_RPC_ACK_WAKING,
) {
    fun encode(): Map<String, Any?> = mapOf(
        K_VERSION to WEAR_RPC_VERSION,
        K_KIND to KIND_ACK,
        K_ID to id,
        K_STATE to state,
    )

    companion object {
        fun decode(map: Map<*, *>): WearRpcAck? {
            if (map[K_KIND] != KIND_ACK) return null
            val id = (map[K_ID] as? String)?.takeIf { it.isNotEmpty() } ?: return null
            val state = (map[K_STATE] as? String)?.takeIf { it.isNotBlank() } ?: WEAR_RPC_ACK_WAKING
            return WearRpcAck(id = id, state = state)
        }
    }
}

private fun Any?.asStrictInt(): Int? = when (this) {
    is Int -> this
    is Long -> toInt().takeIf { it.toLong() == this }
    is Short -> toInt()
    is Byte -> toInt()
    else -> null
}
