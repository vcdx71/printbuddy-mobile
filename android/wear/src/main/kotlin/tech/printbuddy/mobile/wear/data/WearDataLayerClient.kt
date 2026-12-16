package tech.printbuddy.mobile.wear.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Abstraction over the Wear Data Layer so transports can be unit-tested on JVM. */
interface WearMessageBridge {
    suspend fun isReachable(): Boolean
    suspend fun sendMessage(map: Map<String, Any?>)
    val messages: Flow<Map<String, Any?>>
}

interface WearConfigBridge {
    suspend fun latestPendingConfig(): WatchConfig?
    val configs: Flow<WatchConfig>
    suspend fun isPhoneAppInstalled(): Boolean?
    suspend fun openPhoneStore(): Boolean
}

/**
 * Play Services Wear Data Layer client implementing the exact wire format of the
 * phone app's `watch_connectivity` Flutter plugin.
 */
class WearDataLayerClient(context: Context) : WearMessageBridge, WearConfigBridge {
    private val appContext = context.applicationContext
    private val nodeClient = Wearable.getNodeClient(appContext)
    private val messageClient = Wearable.getMessageClient(appContext)
    private val dataClient = Wearable.getDataClient(appContext)
    private val capabilityClient = Wearable.getCapabilityClient(appContext)

    @Volatile
    private var cachedLocalNodeId: String? = null

    private suspend fun localNodeId(): String? {
        cachedLocalNodeId?.let { return it }
        return try {
            nodeClient.localNode.await().id.also { cachedLocalNodeId = it }
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun isReachable(): Boolean = try {
        nodeClient.connectedNodes.await().isNotEmpty()
    } catch (_: Exception) {
        false
    }

    override suspend fun sendMessage(map: Map<String, Any?>) {
        val bytes = WatchWireCodec.encodeMap(map)
        val nodes = nodeClient.connectedNodes.await()
        if (nodes.isEmpty()) throw WearRelayUnreachable()
        for (node in nodes) {
            messageClient.sendMessage(node.id, WatchWireCodec.MESSAGE_PATH, bytes).await()
        }
    }

    override val messages: Flow<Map<String, Any?>> = callbackFlow {
        val listener = MessageClient.OnMessageReceivedListener { event ->
            if (event.path != WatchWireCodec.MESSAGE_PATH) return@OnMessageReceivedListener
            val decoded = WatchWireCodec.decodeMapOrNull(event.data) ?: return@OnMessageReceivedListener
            trySend(decoded)
        }
        messageClient.addListener(listener)
        awaitClose { messageClient.removeListener(listener) }
    }

    override suspend fun latestPendingConfig(): WatchConfig? {
        val selfId = localNodeId()
        val buffer = try {
            dataClient.dataItems.await()
        } catch (_: Exception) {
            return null
        }
        return try {
            var latest: WatchConfig? = null
            for (item in buffer) {
                val uri = item.uri
                if (uri.path != WatchWireCodec.CONTEXT_PATH) continue
                if (selfId != null && uri.host == selfId) continue
                val data = item.data ?: continue
                val map = WatchWireCodec.decodeMapOrNull(data) ?: continue
                WatchConfigCodec.decode(map)?.let { latest = it }
            }
            latest
        } finally {
            buffer.release()
        }
    }

    override val configs: Flow<WatchConfig> = callbackFlow {
        val selfId = localNodeId()
        val listener = DataClient.OnDataChangedListener { events ->
            try {
                for (event in events) {
                    if (event.type != DataEvent.TYPE_CHANGED) continue
                    val uri = event.dataItem.uri
                    if (uri.path != WatchWireCodec.CONTEXT_PATH) continue
                    if (selfId != null && uri.host == selfId) continue
                    val data = event.dataItem.data ?: continue
                    val map = WatchWireCodec.decodeMapOrNull(data) ?: continue
                    WatchConfigCodec.decode(map)?.let { trySend(it) }
                }
            } finally {
                events.release()
            }
        }
        dataClient.addListener(listener)
        awaitClose { dataClient.removeListener(listener) }
    }

    override suspend fun isPhoneAppInstalled(): Boolean? = withTimeoutOrNull(PHONE_CAPABILITY_TIMEOUT_MS) {
        try {
            val nodes = nodeClient.connectedNodes.await()
            if (nodes.isEmpty()) return@withTimeoutOrNull null
            val info = capabilityClient
                .getCapability(PHONE_APP_CAPABILITY, CapabilityClient.FILTER_REACHABLE)
                .await()
            info.nodes.isNotEmpty()
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun openPhoneStore(): Boolean = withTimeoutOrNull(PHONE_CAPABILITY_TIMEOUT_MS) {
        try {
            val intent = Intent(Intent.ACTION_VIEW)
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .setData(Uri.parse("https://play.google.com/store/apps/details?id=${appContext.packageName}"))
            val future = RemoteActivityHelper(appContext).startRemoteActivity(intent)
            suspendCancellableCoroutine { cont ->
                future.addListener(
                    {
                        if (cont.isActive) {
                            cont.resume(runCatching { future.get() }.isSuccess)
                        }
                    },
                    ContextCompat.getMainExecutor(appContext),
                )
            }
        } catch (_: Exception) {
            false
        }
    } ?: false

    companion object {
        // Advertised by the phone flavor in `android/app/src/mobile/res/values/wear.xml`.
        const val PHONE_APP_CAPABILITY = "printbuddy_phone_app"
        private const val PHONE_CAPABILITY_TIMEOUT_MS = 5_000L
    }
}
