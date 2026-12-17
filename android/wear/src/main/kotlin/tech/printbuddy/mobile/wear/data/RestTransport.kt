package tech.printbuddy.mobile.wear.data

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Direct OkHttp REST fallback used when the paired phone is unreachable (or
 * times out on a read). Preserves strict TLS verification: optional custom CA
 * certificates are merged alongside the platform trust anchors rather than
 * disabling certificate checks.
 */
class RestTransport(
    private val profile: ServerProfile,
    private val store: WearStore,
) : WearTransport, WearCameraSource {
    private val baseUrl = profile.baseUrl.trimEnd('/')
    @Volatile
    private var credsSnapshot = store.loadCredentials(baseUrl)

    @Volatile
    private var client: OkHttpClient = buildClient(credsSnapshot)
    private val refreshLock = Mutex()
    private val cameraTokenLock = Mutex()
    private val snapshotSeq = AtomicLong(0)

    @Volatile
    private var currentJwt: String? = credsSnapshot.jwt

    @Volatile
    private var cachedCameraToken: String? = null

    @Volatile
    private var cameraTokenExpiresAtMs: Long = 0L

    override fun reloadCredentials() {
        val fresh = store.loadCredentials(baseUrl)
        val tlsChanged = fresh.ca != credsSnapshot.ca || fresh.clientCert != credsSnapshot.clientCert
        credsSnapshot = fresh
        if (fresh.jwt != null) currentJwt = fresh.jwt
        invalidateCameraToken()
        if (tlsChanged) {
            client = buildClient(fresh)
        }
    }

    override suspend fun getFleet(): WearFleet = coroutineScope {
        val pendingDeferred = async {
            runCatching {
                val arr = getJsonArray("/api/v1/queue/?status=pending")
                WatchWireCodec.jsonToList(arr).count {
                    it.asStringMap()?.get("status").toString().equals("pending", ignoreCase = true)
                }
            }.getOrNull()
        }
        val printersArr = getJsonArray("/api/v1/printers/")
        val rawPrinters = WatchWireCodec.jsonToList(printersArr).mapNotNull { it.asStringMap() }
        val statuses = rawPrinters.map { p ->
            val id = p["id"].asIntOrNull()
            async {
                if (id == null) null
                else runCatching {
                    WatchWireCodec.jsonToMap(getJsonObject("/api/v1/printers/$id/status"))
                }.getOrNull()
            }
        }.awaitAll()

        val anyAwaiting = statuses.any { it?.get("awaiting_plate_clear").asBoolOrNull() == true }
        val plateGate = if (anyAwaiting) readPlateGate() else null

        val rows = rawPrinters.mapIndexed { i, p ->
            buildMap<String, Any?> {
                put("printer", p)
                statuses[i]?.let { put("status", it) }
            }
        }
        val raw = buildMap<String, Any?> {
            put("printers", rows)
            pendingDeferred.await()?.let { put("queuePending", it) }
            plateGate?.let { put("plateGate", it) }
        }
        WearFleet.fromMap(raw)
    }

    private suspend fun readPlateGate(): Boolean? = runCatching {
        val settings = WatchWireCodec.jsonToMap(getJsonObject("/api/v1/settings/"))
        settings["require_plate_clear"].asBoolOrNull()
    }.getOrNull()

    override suspend fun getServerVersion(): String? = runCatching {
        getJsonObject("/api/v1/updates/version").optString("version").takeIf { it.isNotBlank() }
    }.getOrNull()

    override suspend fun pause(printerId: Int) {
        postEmpty("/api/v1/printers/$printerId/print/pause")
    }

    override suspend fun resume(printerId: Int) {
        postEmpty("/api/v1/printers/$printerId/print/resume")
    }

    override suspend fun stop(printerId: Int) {
        postEmpty("/api/v1/printers/$printerId/print/stop")
    }

    override suspend fun clearPlate(printerId: Int) {
        postEmpty("/api/v1/printers/$printerId/clear-plate")
    }

    override suspend fun startNext(printerId: Int) {
        val pending = WatchWireCodec.jsonToList(getJsonArray("/api/v1/queue/?status=pending"))
            .mapNotNull { it.asStringMap()?.let(QueueItem::fromMap) }
            .filter { it.printerId == printerId || it.printerId == null }
            .sortedBy { it.position }
        val first = pending.firstOrNull() ?: throw EmptyQueueException()
        if (first.printerId == null) {
            patchJson("/api/v1/queue/${first.id}", JSONObject().put("printer_id", printerId))
        }
        postEmpty("/api/v1/queue/${first.id}/start")
    }

    override suspend fun clearHmsErrors(printerId: Int) {
        postEmpty("/api/v1/printers/$printerId/hms/clear")
    }

    override suspend fun executeHmsAction(
        printerId: Int,
        printError: String,
        action: String,
        jobId: String?,
    ) {
        val body = JSONObject()
            .put("print_error", printError)
            .put("action", action)
        if (jobId != null) body.put("job_id", jobId)
        postJson("/api/v1/printers/$printerId/hms/execute-action", body)
    }

    override suspend fun getPlug(printerId: Int): SmartPlugReading? {
        val plugs = WatchWireCodec.jsonToList(getJsonArray("/api/v1/smart-plugs/"))
            .mapNotNull { it.asStringMap()?.let(SmartPlug::fromMap) }
        val best = SmartPlug.forPrinterCard(plugs, printerId) ?: return null
        val status = runCatching {
            SmartPlugStatus.fromMap(WatchWireCodec.jsonToMap(getJsonObject("/api/v1/smart-plugs/${best.id}/status")))
        }.getOrNull()
        return SmartPlugReading(best, status)
    }

    override suspend fun setPlug(printerId: Int, plugId: Int, on: Boolean) {
        val body = JSONObject().put("action", if (on) "on" else "off")
        postJson("/api/v1/smart-plugs/$plugId/control", body)
    }

    override suspend fun getCameraHaSelects(printerId: Int): List<HaSelectState> =
        WatchWireCodec.jsonToList(
            getJsonArray("/api/v1/ha-selects/by-printer/$printerId/states?surface=camera"),
        ).mapNotNull { it.asStringMap()?.let(HaSelectState::fromMap) }

    override suspend fun chooseHaSelectOption(selectId: Int, option: String): HaSelectState {
        val raw = execute(
            "/api/v1/ha-selects/$selectId/select",
            "POST",
            JSONObject().put("option", option).toString().toRequestBody(JSON_MEDIA),
        )
        return HaSelectState.fromMap(WatchWireCodec.jsonToMap(JSONObject(raw)))
            ?: throw IOException("Malformed HA select state response")
    }

    override suspend fun queueCall(op: WearQueueOp, args: Map<String, Any?>): Map<String, Any?> = when (op) {
        WearQueueOp.LIST -> {
            val pending = WatchWireCodec.jsonToList(getJsonArray("/api/v1/queue/?status=pending"))
                .mapNotNull { it.asStringMap() }
            val printing = WatchWireCodec.jsonToList(getJsonArray("/api/v1/queue/?status=printing"))
                .mapNotNull { it.asStringMap() }
            val byId = LinkedHashMap<Int, Map<String, Any?>>()
            for (row in pending + printing) {
                row["id"].asIntOrNull()?.let { byId[it] = row }
            }
            val items = byId.values.toList()
            mapOf(
                "items" to items,
                "startable" to items.mapNotNull { it["id"].asIntOrNull() },
                "claims" to emptyList<Int>(),
                "mayDuplicate" to true,
                "plateGate" to (readPlateGate() == true),
            )
        }
        WearQueueOp.HISTORY -> {
            val limit = args["limit"].asIntOrNull() ?: 20
            val body = execute("/api/v1/queue/history?sort_by=date&reverse=false&limit=$limit", "GET", null)
            if (body.trimStart().startsWith("{")) {
                val obj = WatchWireCodec.jsonToMap(JSONObject(body))
                val items = obj["items"].asList().mapNotNull { it.asStringMap() }
                mapOf(
                    "items" to items,
                    "total" to (obj["total"].asIntOrNull() ?: items.size),
                    "removable" to items.mapNotNull { it["id"].asIntOrNull() },
                    "mayClear" to true,
                )
            } else {
                val items = WatchWireCodec.jsonToList(JSONArray(body)).mapNotNull { it.asStringMap() }
                mapOf(
                    "items" to items.take(limit),
                    "total" to items.size,
                    "removable" to items.take(limit).mapNotNull { it["id"].asIntOrNull() },
                    "mayClear" to true,
                )
            }
        }
        WearQueueOp.MAPPING -> {
            val itemId = args["itemId"].asIntOrNull() ?: throw WearHttpException(400, "badRequest")
            val printerId = args["printerId"].asIntOrNull() ?: throw WearHttpException(400, "badRequest")
            val row = WatchWireCodec.jsonToMap(getJsonObject("/api/v1/queue/$itemId"))
            val archiveId = row["archive_id"].asIntOrNull()
            val libId = row["library_file_id"].asIntOrNull()
            val plateId = row["plate_id"].asIntOrNull() ?: 1
            val reqs = when {
                archiveId != null -> runCatching {
                    WatchWireCodec.jsonToMap(getJsonObject("/api/v1/archives/$archiveId/filament-requirements?plate_id=$plateId"))
                }.getOrDefault(emptyMap())
                libId != null -> runCatching {
                    WatchWireCodec.jsonToMap(getJsonObject("/api/v1/library/files/$libId/filament-requirements?plate_id=$plateId"))
                }.getOrDefault(emptyMap())
                else -> emptyMap()
            }
            val status = runCatching {
                WatchWireCodec.jsonToMap(getJsonObject("/api/v1/printers/$printerId/status"))
            }.getOrNull()
            val remain = runCatching {
                WatchWireCodec.jsonToMap(getJsonObject("/api/v1/printers/$printerId/inventory-remain"))
            }.getOrNull()
            buildMap {
                put("item", row)
                put("requirements", reqs)
                status?.let { put("status", it) }
                remain?.let { put("remain", it) }
            }
        }
        WearQueueOp.REORDER -> {
            val ids = args["ids"].asList().mapNotNull { it.asIntOrNull() }
            val items = JSONArray().apply {
                ids.forEachIndexed { idx, id ->
                    put(JSONObject().put("id", id).put("position", idx + 1))
                }
            }
            postJson("/api/v1/queue/reorder", JSONObject().put("items", items))
            emptyMap()
        }
        WearQueueOp.START -> {
            val itemId = args["itemId"].asIntOrNull() ?: throw WearHttpException(400, "badRequest")
            val printerId = args["printerId"].asIntOrNull()
            val mapping = (args["mapping"] as? List<*>)?.map { it.asIntOrNull() ?: -1 }
            if (printerId != null || mapping != null) {
                val patch = JSONObject()
                printerId?.let { patch.put("printer_id", it) }
                mapping?.let { patch.put("ams_mapping", JSONArray(it)) }
                patchJson("/api/v1/queue/$itemId", patch)
            }
            postEmpty("/api/v1/queue/$itemId/start")
            emptyMap()
        }
        WearQueueOp.SAVE_MAPPING -> {
            val itemId = args["itemId"].asIntOrNull() ?: throw WearHttpException(400, "badRequest")
            val mapping = (args["mapping"] as? List<*>)?.map { it.asIntOrNull() ?: -1 } ?: emptyList()
            patchJson("/api/v1/queue/$itemId", JSONObject().put("ams_mapping", JSONArray(mapping)))
            emptyMap()
        }
        WearQueueOp.CANCEL -> {
            val itemId = args["itemId"].asIntOrNull() ?: throw WearHttpException(400, "badRequest")
            postEmpty("/api/v1/queue/$itemId/cancel")
            emptyMap()
        }
        WearQueueOp.STOP -> {
            val itemId = args["itemId"].asIntOrNull() ?: throw WearHttpException(400, "badRequest")
            postEmpty("/api/v1/queue/$itemId/stop")
            emptyMap()
        }
        WearQueueOp.DELETE -> {
            val itemId = args["itemId"].asIntOrNull() ?: throw WearHttpException(400, "badRequest")
            execute("/api/v1/queue/$itemId", "DELETE", null)
            mapOf("deleted" to true)
        }
        WearQueueOp.DUPLICATE -> {
            val itemId = args["itemId"].asIntOrNull() ?: throw WearHttpException(400, "badRequest")
            val raw = execute(
                "/api/v1/queue/duplicate",
                "POST",
                JSONObject().put("item_ids", JSONArray().put(itemId)).toString().toRequestBody(JSON_MEDIA),
            )
            val obj = runCatching { JSONObject(raw) }.getOrNull()
            val created = obj?.optJSONArray("created")?.length() ?: 1
            val skipped = obj?.optInt("skipped", 0) ?: 0
            mapOf("created" to created, "skipped" to skipped)
        }
        WearQueueOp.RESUME_PRINTER, WearQueueOp.RESUME_MODEL -> {
            // Queue failure-resume routes are served through the phone relay.
            throw WearRelayUnreachable()
        }
        WearQueueOp.CLEAR_HISTORY -> {
            val raw = execute("/api/v1/queue/history/clear", "POST", EMPTY_BODY)
            val obj = runCatching { JSONObject(raw) }.getOrNull()
            mapOf(
                "cleared" to (obj?.optInt("cleared", 0) ?: 0),
                "kept" to (obj?.optInt("kept", 0) ?: 0),
            )
        }
        WearQueueOp.REREAD_AMS -> {
            val printerId = args["printerId"].asIntOrNull() ?: throw WearHttpException(400, "badRequest")
            postEmpty("/api/v1/printers/$printerId/refresh-status")
            emptyMap()
        }
    }

    private suspend fun getJsonObject(path: String): JSONObject =
        JSONObject(execute(path, "GET", null))

    private suspend fun getJsonArray(path: String): JSONArray =
        JSONArray(execute(path, "GET", null))

    private suspend fun postEmpty(path: String) {
        execute(path, "POST", EMPTY_BODY)
    }

    private suspend fun postJson(path: String, body: JSONObject) {
        execute(path, "POST", body.toString().toRequestBody(JSON_MEDIA))
    }

    private suspend fun patchJson(path: String, body: JSONObject) {
        execute(path, "PATCH", body.toString().toRequestBody(JSON_MEDIA))
    }

    private fun invalidateCameraToken() {
        cachedCameraToken = null
        cameraTokenExpiresAtMs = 0L
    }

    private suspend fun cameraStreamToken(forceRefresh: Boolean = false): String {
        val now = System.currentTimeMillis()
        val cached = cachedCameraToken
        if (!forceRefresh && cached != null && now < cameraTokenExpiresAtMs) return cached
        return cameraTokenLock.withLock {
            val again = cachedCameraToken
            if (!forceRefresh && again != null && System.currentTimeMillis() < cameraTokenExpiresAtMs) {
                return@withLock again
            }
            val raw = execute("/api/v1/printers/camera/stream-token", "POST", EMPTY_BODY)
            val token = JSONObject(raw).optString("token").takeIf { it.isNotBlank() }
                ?: throw WearHttpException(502, "badResponse")
            cachedCameraToken = token
            cameraTokenExpiresAtMs = System.currentTimeMillis() + CAMERA_TOKEN_TTL_MS
            token
        }
    }

    override suspend fun streamCamera(printerId: Int, onFrame: suspend (ByteArray) -> Unit) {
        streamCameraInternal(printerId, forceTokenRefresh = false, onFrame = onFrame)
    }

    private suspend fun streamCameraInternal(
        printerId: Int,
        forceTokenRefresh: Boolean,
        onFrame: suspend (ByteArray) -> Unit,
    ) {
        val token = cameraStreamToken(forceRefresh = forceTokenRefresh)
        val httpUrl = "$baseUrl/api/v1/printers/$printerId/camera/stream".toHttpUrl()
            .newBuilder()
            .addQueryParameter("token", token)
            .build()
        val reqBuilder = Request.Builder()
            .url(httpUrl)
            .header("Accept", "multipart/x-mixed-replace, image/jpeg, */*")
            .get()
        // Camera endpoints authenticate via `?token=` (not Bearer/X-API-Key), but still
        // pass any Cloudflare Access edge credential when fronting HTTPS.
        applyEdgeHeaders(reqBuilder, httpUrl.toString())
        val streamClient = client.newBuilder()
            .readTimeout(CAMERA_STREAM_READ_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
        val retryAfter401 = withContext(Dispatchers.IO) {
            val call = streamClient.newCall(reqBuilder.build())
            val cancelHandle = coroutineContext.job.invokeOnCompletion { call.cancel() }
            try {
                call.execute().use { resp ->
                    if (resp.code == 401 && !forceTokenRefresh) {
                        invalidateCameraToken()
                        return@withContext true
                    }
                    if (!resp.isSuccessful) {
                        throw httpExceptionFrom(resp)
                    }
                    val input = resp.body.byteStream()
                    val splitter = MjpegFrameSplitter()
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read < 0) break
                        splitter.feed(buf, read) { frame ->
                            coroutineContext.ensureActive()
                            onFrame(frame)
                        }
                    }
                    false
                }
            } catch (e: IOException) {
                coroutineContext.ensureActive()
                throw e
            } finally {
                cancelHandle.dispose()
                call.cancel()
            }
        }
        if (retryAfter401) {
            streamCameraInternal(printerId, forceTokenRefresh = true, onFrame = onFrame)
        }
    }

    override suspend fun fetchCameraSnapshot(printerId: Int): ByteArray =
        fetchCameraSnapshotInternal(printerId, forceTokenRefresh = false)

    private suspend fun fetchCameraSnapshotInternal(
        printerId: Int,
        forceTokenRefresh: Boolean,
    ): ByteArray {
        val token = cameraStreamToken(forceRefresh = forceTokenRefresh)
        val seq = snapshotSeq.incrementAndGet()
        val httpUrl = "$baseUrl/api/v1/printers/$printerId/camera/snapshot".toHttpUrl()
            .newBuilder()
            .addQueryParameter("token", token)
            .addQueryParameter("n", seq.toString())
            .build()
        val reqBuilder = Request.Builder()
            .url(httpUrl)
            .header("Accept", "image/jpeg, */*")
            .get()
        applyEdgeHeaders(reqBuilder, httpUrl.toString())
        val result: ByteArray? = withContext(Dispatchers.IO) {
            val call = client.newCall(reqBuilder.build())
            val cancelHandle = coroutineContext.job.invokeOnCompletion { call.cancel() }
            try {
                call.execute().use { resp ->
                    if (resp.code == 401 && !forceTokenRefresh) {
                        invalidateCameraToken()
                        return@withContext null
                    }
                    if (!resp.isSuccessful) {
                        throw httpExceptionFrom(resp)
                    }
                    val input = resp.body.byteStream()
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read < 0) break
                        total += read
                        if (total > MjpegFrameSplitter.DEFAULT_MAX_FRAME_BYTES) {
                            throw IOException("Snapshot exceeds size cap")
                        }
                        out.write(buf, 0, read)
                    }
                    val bytes = out.toByteArray()
                    if (bytes.isEmpty()) throw IOException("Empty snapshot")
                    bytes
                }
            } catch (e: IOException) {
                coroutineContext.ensureActive()
                throw e
            } finally {
                cancelHandle.dispose()
                call.cancel()
            }
        }
        return result ?: fetchCameraSnapshotInternal(printerId, forceTokenRefresh = true)
    }

    private fun applyAuthHeaders(reqBuilder: Request.Builder) {
        when (profile.authMode) {
            AuthMode.API_KEY -> credsSnapshot.apiKey?.let { reqBuilder.header("X-API-Key", it) }
            AuthMode.JWT -> currentJwt?.let { reqBuilder.header("Authorization", "Bearer $it") }
            AuthMode.NONE -> Unit
        }
    }

    private fun applyEdgeHeaders(reqBuilder: Request.Builder, url: String) {
        credsSnapshot.edge?.takeIf { it.appliesTo(url) }?.let { edge ->
            when (edge) {
                is EdgeAccessConfig.ServiceToken -> {
                    reqBuilder.header("CF-Access-Client-Id", edge.clientId)
                    reqBuilder.header("CF-Access-Client-Secret", edge.clientSecret)
                }
                is EdgeAccessConfig.BrowserSession -> {
                    reqBuilder.header("Cookie", "CF_Authorization=${edge.cookie}")
                }
            }
        }
    }

    private fun httpExceptionFrom(resp: Response): WearHttpException {
        val text = runCatching { resp.body.string() }.getOrDefault("")
        val detail = runCatching { JSONObject(text).optString("detail") }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
        val code = when (resp.code) {
            401 -> "unauthorized"
            403 -> "forbidden"
            404 -> "notFound"
            429 -> "tooManyAttempts"
            else -> "badResponse"
        }
        return WearHttpException(resp.code, code, detail)
    }

    private suspend fun execute(
        path: String,
        method: String,
        body: RequestBody?,
        allowRetry: Boolean = true,
    ): String = withContext(Dispatchers.IO) {
        val url = "$baseUrl$path"
        val reqBuilder = Request.Builder().url(url).method(method, body)
        applyAuthHeaders(reqBuilder)
        applyEdgeHeaders(reqBuilder, url)
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (resp.isSuccessful) return@withContext resp.body.string()
            if (resp.code == 401 && allowRetry && profile.authMode == AuthMode.JWT && tryRefreshJwt()) {
                return@withContext execute(path, method, body, allowRetry = false)
            }
            throw httpExceptionFrom(resp)
        }
    }

    private suspend fun tryRefreshJwt(): Boolean {
        val user = credsSnapshot.username ?: return false
        val pass = credsSnapshot.password ?: return false
        return refreshLock.withLock {
            val payload = JSONObject().put("username", user).put("password", pass)
                .toString().toRequestBody(JSON_MEDIA)
            val req = Request.Builder().url("$baseUrl/api/v1/auth/login").post(payload).build()
            runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching false
                    val obj = JSONObject(resp.body.string())
                    if (obj.optBoolean("requires_2fa", false)) return@runCatching false
                    val token = obj.optString("access_token").takeIf { it.isNotBlank() }
                        ?: return@runCatching false
                    currentJwt = token
                    store.updateJwt(token)
                    true
                }
            }.getOrDefault(false)
        }
    }

    override fun close() {
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private val EMPTY_BODY = ByteArray(0).toRequestBody(null)
        private const val CAMERA_TOKEN_TTL_MS = 55 * 60_000L
        private const val CAMERA_STREAM_READ_TIMEOUT_S = 15L

        private fun buildClient(creds: StoredCredentials): OkHttpClient {
            val builder = OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(12, TimeUnit.SECONDS)
                .writeTimeout(12, TimeUnit.SECONDS)
            if (creds.ca != null || creds.clientCert != null) {
                runCatching {
                    val trustManager = buildTrustManager(creds.ca)
                    val keyManagers = creds.clientCert?.let(::buildKeyManagers)
                    val ssl = SSLContext.getInstance("TLS")
                    ssl.init(keyManagers, arrayOf(trustManager), SecureRandom())
                    builder.sslSocketFactory(ssl.socketFactory, trustManager)
                }
            }
            return builder.build()
        }

        private fun buildTrustManager(ca: CustomCaConfig?): X509TrustManager {
            val defaultTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                .apply { init(null as KeyStore?) }
            val defaultTm = defaultTmf.trustManagers.filterIsInstance<X509TrustManager>().first()
            if (ca == null) return defaultTm
            val cf = CertificateFactory.getInstance("X.509")
            val customCerts = cf.generateCertificates(ByteArrayInputStream(ca.pem.toByteArray(Charsets.UTF_8)))
            val merged = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
            defaultTm.acceptedIssuers.forEachIndexed { i, cert ->
                merged.setCertificateEntry("sys_$i", cert)
            }
            customCerts.forEachIndexed { i, cert ->
                merged.setCertificateEntry("custom_$i", cert)
            }
            val mergedTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                .apply { init(merged) }
            return mergedTmf.trustManagers.filterIsInstance<X509TrustManager>().first()
        }

        private fun buildKeyManagers(cert: ClientCertConfig) = run {
            val ks = KeyStore.getInstance("PKCS12")
            val bytes = Base64.decode(cert.dataBase64, Base64.DEFAULT)
            ks.load(ByteArrayInputStream(bytes), cert.password.toCharArray())
            KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(ks, cert.password.toCharArray())
            }.keyManagers
        }
    }
}
