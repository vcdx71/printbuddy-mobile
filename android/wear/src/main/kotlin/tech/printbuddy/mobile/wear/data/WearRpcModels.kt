package tech.printbuddy.mobile.wear.data

import kotlin.random.Random
import kotlin.random.nextUInt

const val WEAR_RPC_VERSION = 2
const val WEAR_RPC_ACK_WAKING = "waking"

const val WEAR_CHANNEL_TIMEOUT_MS = 2_000L
const val WEAR_RELAY_TIMEOUT_MS = 4_000L
const val WEAR_PLUG_TIMEOUT_MS = 12_000L
const val WEAR_QUEUE_TIMEOUT_MS = 15_000L
const val WEAR_WAKE_TIMEOUT_MS = 15_000L

enum class WearRpcRetry { READ, IDEMPOTENT, DESTRUCTIVE }

/** Wire action names mirroring `lib/core/watch/wear_rpc.dart`. */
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

    /**
     * Only reads may fall back to direct REST after a relay timeout; a timed-out
     * command may have already executed on the phone with its reply lost.
     */
    val mayRepeatOverRest: Boolean get() = retry == WearRpcRetry.READ
}

/** Wire queue operation names mirroring `lib/core/watch/wear_queue_op.dart`. */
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
        fun create(
            action: WearRpcAction,
            printerId: Int? = null,
            printError: String? = null,
            hmsAction: String? = null,
            jobId: String? = null,
            plugId: Int? = null,
            args: Map<String, Any?>? = null,
        ): WearRpcRequest {
            val nowPart = System.nanoTime().toULong().toString(36)
            val randPart = Random.nextUInt().toString(36)
            return WearRpcRequest(
                id = "$nowPart-$randPart",
                action = action,
                printerId = printerId,
                printError = printError,
                hmsAction = hmsAction,
                jobId = jobId,
                plugId = plugId,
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
    companion object {
        @Suppress("UNCHECKED_CAST")
        fun decode(map: Map<String, Any?>): WearRpcResponse? {
            if (map[K_KIND] != KIND_RESPONSE) return null
            val id = (map[K_ID] as? String)?.takeIf { it.isNotEmpty() } ?: return null
            if (map[K_OK] == true) {
                return WearRpcResponse(id = id, ok = true, data = map[K_DATA] as? Map<String, Any?>)
            }
            val error = (map[K_ERROR] as? String)?.takeIf { it.isNotEmpty() } ?: "unknown"
            val reason = (map[K_REASON] as? String)?.takeIf { it.isNotEmpty() }
            return WearRpcResponse(id = id, ok = false, error = error, reason = reason)
        }
    }
}

data class WearRpcAck(
    val id: String,
    val state: String = WEAR_RPC_ACK_WAKING,
) {
    companion object {
        fun decode(map: Map<String, Any?>): WearRpcAck? {
            if (map[K_KIND] != KIND_ACK) return null
            val id = (map[K_ID] as? String)?.takeIf { it.isNotEmpty() } ?: return null
            val state = (map[K_STATE] as? String)?.takeIf { it.isNotEmpty() } ?: WEAR_RPC_ACK_WAKING
            return WearRpcAck(id = id, state = state)
        }
    }
}

/** Phone was definitely not reached (safe to fall back to REST). */
class WearRelayUnreachable(message: String = "Phone unreachable") : Exception(message)

/** No response within deadline (ambiguous: only reads may fall back to REST). */
class WearRelayTimeout(message: String = "Phone did not respond") : Exception(message)

/** Phone or server executed the request and returned an error code. */
class WearRelayRemoteError(val code: String, val reason: String? = null) :
    Exception(if (reason.isNullOrBlank()) code else "$code: $reason")

/** `startNext` found no pending jobs for the printer. */
class EmptyQueueException : Exception("empty-queue")

/** Direct REST HTTP/network error. */
class WearHttpException(val statusCode: Int, val code: String, val detail: String? = null) :
    Exception(detail ?: "HTTP $statusCode ($code)")

fun isTransportError(t: Throwable): Boolean =
    t is WearRelayUnreachable ||
        t is WearRelayTimeout ||
        t is WearRelayRemoteError ||
        t is WearHttpException ||
        t is java.io.IOException

fun isForbiddenError(t: Throwable): Boolean =
    (t is WearRelayRemoteError && t.code == "forbidden") ||
        (t is WearHttpException && (t.statusCode == 403 || t.code == "forbidden"))

fun serverDetailOf(t: Throwable): String? = when (t) {
    is WearRelayRemoteError -> t.reason
    is WearHttpException -> t.detail
    else -> null
}
