package tech.printbuddy.mobile.phone.wear

import android.app.ActivityManager
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import tech.printbuddy.mobile.phone.data.net.WatchWireCodec
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Sole phone-side Wear OS `MessageClient` listener for the native `:mobile` app.
 *
 * Declared `exported="true"` in `AndroidManifest.xml` without `pathPrefix`
 * because the shared RPC channel [WatchWireCodec.MESSAGE_PATH] is
 * `"watch_connectivity"` (no leading slash — `WearDataLayerClient` in `:wear`
 * filters incoming `MessageEvent`s against the exact same unslashed path).
 *
 * Play Services invokes [onMessageReceived] on a background thread and binds
 * the process for the duration of the call, so it blocks with `runBlocking` +
 * `withTimeout` until the response has been handed to `MessageClient`.
 */
class PhoneWearRelayListenerService : WearableListenerService() {

    override fun onMessageReceived(messageEvent: MessageEvent) {
        processMessage(
            path = messageEvent.path,
            data = messageEvent.data,
            sourceNodeId = messageEvent.sourceNodeId,
            firstRequestFlag = firstRequest,
            isConnected = ::isConnectedNode,
            isForeground = ::isProcessInForeground,
            dispatcherProvider = { (applicationContext as? WearRelayHost)?.wearRpcDispatcher() },
            sendMessage = ::sendWearMessage,
        )
    }

    private fun isConnectedNode(nodeId: String): Boolean = try {
        Tasks.await(
            Wearable.getNodeClient(this).connectedNodes,
            NODE_CHECK_TIMEOUT_SECONDS,
            TimeUnit.SECONDS,
        ).any { it.id == nodeId }
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        false
    } catch (_: Exception) {
        // Fail closed: reject unknown or unverifiable senders without ack/reply.
        false
    }

    private fun sendWearMessage(
        nodeId: String,
        path: String,
        bytes: ByteArray,
        awaitDelivery: Boolean,
    ) {
        try {
            val task = Wearable.getMessageClient(this).sendMessage(nodeId, path, bytes)
            if (awaitDelivery) {
                Tasks.await(task, WEAR_CHANNEL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (_: Exception) {
            // Watch left range mid-request; its own timeout handles recovery.
        }
    }

    private fun isProcessInForeground(): Boolean = try {
        val info = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(info)
        info.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    } catch (_: Throwable) {
        false
    }

    companion object {
        private const val NODE_CHECK_TIMEOUT_SECONDS = 3L
        private const val DEFAULT_DISPATCH_TIMEOUT_MS = 12_000L
        private const val QUEUE_DISPATCH_TIMEOUT_MS = 14_000L

        // Wear OS MessageClient enforces a 100 KB payload limit per message.
        private const val MAX_MESSAGE_BYTES = 100 * 1024

        private val firstRequest = AtomicBoolean(true)

        /**
         * Pure ingress pipeline shared by [onMessageReceived] and JVM unit tests.
         *
         * 1. Rejects any path other than `"watch_connectivity"` (no leading slash).
         * 2. Verifies `sourceNodeId` is a currently connected node (3 s timeout,
         *    fail closed) before deserializing [data], consuming [firstRequestFlag],
         *    or sending any ack/reply.
         * 3. Decodes strictly via [WatchWireCodec.decodeMapOrNull] and requires a
         *    valid [WearRpcRequest] with a non-blank `id` and known action.
         * 4. Computes `wokeFromBackground` and silently drops destructive v1
         *    requests (`!mayRunOnWake`) before sending an ack or executing.
         * 5. Sends `WearRpcAck(id, "waking")` on `"watch_connectivity"` first,
         *    dispatches synchronously within the action's timeout, and sends
         *    the encoded response on `"watch_connectivity"`.
         */
        internal fun processMessage(
            path: String,
            data: ByteArray,
            sourceNodeId: String,
            firstRequestFlag: AtomicBoolean = firstRequest,
            isConnected: (String) -> Boolean,
            isForeground: () -> Boolean,
            dispatcherProvider: () -> WearRpcDispatcher?,
            sendMessage: (nodeId: String, path: String, bytes: ByteArray, awaitDelivery: Boolean) -> Unit,
            timeoutOverrideMs: Long? = null,
        ) {
            if (path != WatchWireCodec.MESSAGE_PATH) return
            if (sourceNodeId.isBlank()) return

            val connected = try {
                isConnected(sourceNodeId)
            } catch (_: Exception) {
                false
            }
            if (!connected) return

            val rawMap = WatchWireCodec.decodeMapOrNull(data) ?: return
            val request = WearRpcRequest.decode(rawMap) ?: return
            if (request.id.isBlank()) return

            val isFirst = firstRequestFlag.compareAndSet(true, false)
            val wokeFromBackground = isFirst && !isForeground()
            if (wokeFromBackground && !request.mayRunOnWake) return

            val dispatcher = dispatcherProvider() ?: return

            // Extend the watch's deadline to 15 s before any network I/O.
            // Both ack and reply travel on "watch_connectivity" (no leading slash).
            val ackBytes = WatchWireCodec.encodeMap(
                WearRpcAck(request.id, WEAR_RPC_ACK_WAKING).encode(),
            )
            sendMessage(sourceNodeId, WatchWireCodec.MESSAGE_PATH, ackBytes, false)

            val timeoutMs = timeoutOverrideMs ?: when (request.action) {
                WearRpcAction.QUEUE_READ,
                WearRpcAction.QUEUE_WRITE,
                WearRpcAction.QUEUE_DUPLICATE,
                -> QUEUE_DISPATCH_TIMEOUT_MS
                else -> DEFAULT_DISPATCH_TIMEOUT_MS
            }

            val replyMap = try {
                runBlocking {
                    withTimeout(timeoutMs) {
                        // Forward rawMap untouched so sender `v` is never promoted.
                        dispatcher.dispatch(rawMap, wokeFromBackground = wokeFromBackground)
                    }
                }
            } catch (_: TimeoutCancellationException) {
                return
            } catch (_: CancellationException) {
                return
            } catch (_: Exception) {
                return
            }
            if (replyMap.isEmpty()) return

            val encoded = WatchWireCodec.encodeMap(replyMap)
            val outbound = if (encoded.size <= MAX_MESSAGE_BYTES) {
                encoded
            } else {
                WatchWireCodec.encodeMap(
                    WearRpcResponse.failure(request.id, WearRpcDispatcher.ERR_PHONE_ERROR).encode(),
                )
            }
            sendMessage(sourceNodeId, WatchWireCodec.MESSAGE_PATH, outbound, true)
        }
    }
}
