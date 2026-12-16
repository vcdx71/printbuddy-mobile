package tech.printbuddy.mobile.phone.wear

import android.content.Context
import android.net.Uri
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import tech.printbuddy.mobile.phone.data.net.WatchWireCodec
import tech.printbuddy.mobile.phone.data.store.PhoneStore
import tech.printbuddy.mobile.phone.data.store.WatchConfig
import tech.printbuddy.mobile.phone.data.store.WatchConfigCodec

/**
 * Phone-to-watch configuration publisher over the Wear Data Layer.
 *
 * Writes raw Java-serialized `HashMap` bytes (not a `DataMap`) via
 * [PutDataRequest.create] on [WatchWireCodec.CONTEXT_PATH]
 * (`"/watch_connectivity"`, with leading slash) so the shipped `:wear` app
 * reads them identically from both `dataClient.dataItems` (cold start) and
 * `DataEvent.TYPE_CHANGED` (live).
 *
 * Omitting `ca`, `clientCert`, or `edge` clears the corresponding credential on
 * the watch. When no server profile is saved, the local node's latched data
 * item at `"/watch_connectivity"` is deleted so stale secrets do not remain on
 * the Data Layer after sign-out.
 */
class WatchConfigSync internal constructor(
    private val appContext: Context?,
    private val configProvider: () -> WatchConfig?,
    private val dataPusher: (suspend (ByteArray?) -> Boolean)? = null,
) {
    constructor(context: Context, store: PhoneStore) : this(
        appContext = context.applicationContext,
        configProvider = store::buildWatchConfig,
        dataPusher = null,
    )

    /**
     * Builds the current [WatchConfig] snapshot (including `accentSeed` /
     * `accentVariant` and omitting absent `ca` / `clientCert` / `edge`), or
     * `null` when no server profile is configured.
     */
    fun buildConfig(): WatchConfig? = configProvider()

    /**
     * Pushes the current [WatchConfig] to the Wear Data Layer, or deletes the
     * local node's latched config item when signed out ([buildConfig] is
     * `null`). Best-effort: returns `false` when no watch / Play Services Data
     * Layer is available or when the operation times out, never throwing for
     * Data Layer errors and never logging credentials.
     */
    suspend fun syncNow(): Boolean = try {
        val bytes = withContext(Dispatchers.IO) {
            buildConfig()?.let(WatchConfigCodec::encodeBytes)
        }
        if (bytes != null && bytes.size > MAX_DATA_ITEM_BYTES) {
            return false
        }
        val pusher = dataPusher
        if (pusher != null) {
            pusher(bytes)
        } else {
            val ctx = appContext ?: return false
            withContext(Dispatchers.IO) {
                withTimeout(SYNC_TIMEOUT_MS) {
                    pushToDataLayer(ctx, bytes)
                }
            }
        }
    } catch (_: TimeoutCancellationException) {
        false
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private suspend fun pushToDataLayer(context: Context, bytes: ByteArray?): Boolean {
        val dataClient = Wearable.getDataClient(context)
        if (bytes == null) {
            val localNodeId = try {
                Wearable.getNodeClient(context).localNode.await().id
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            val uri = Uri.Builder()
                .scheme(PutDataRequest.WEAR_URI_SCHEME)
                .apply {
                    if (!localNodeId.isNullOrEmpty()) authority(localNodeId)
                }
                .path(WatchWireCodec.CONTEXT_PATH)
                .build()
            dataClient.deleteDataItems(uri, DataClient.FILTER_LITERAL).await()
            return true
        }
        val request = PutDataRequest.create(WatchWireCodec.CONTEXT_PATH).apply {
            data = bytes
            setUrgent()
        }
        dataClient.putDataItem(request).await()
        return true
    }

    companion object {
        private const val SYNC_TIMEOUT_MS = 5_000L

        // Wear Data Layer enforces a 100 KB payload limit per DataItem.
        private const val MAX_DATA_ITEM_BYTES = 100 * 1024

        internal fun encodePayload(config: WatchConfig?): ByteArray? =
            config?.let(WatchConfigCodec::encodeBytes)

        internal fun decodePayload(bytes: ByteArray): WatchConfig? =
            WatchWireCodec.decodeMapOrNull(bytes)?.let(WatchConfigCodec::decode)
    }
}
