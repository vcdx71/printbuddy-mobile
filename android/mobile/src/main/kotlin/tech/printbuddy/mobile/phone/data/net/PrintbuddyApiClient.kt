package tech.printbuddy.mobile.phone.data.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import okio.source
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.model.parseJsonObjectOrNull
import tech.printbuddy.mobile.phone.data.store.AuthMode
import tech.printbuddy.mobile.phone.data.store.ClientCertConfig
import tech.printbuddy.mobile.phone.data.store.CustomCaConfig
import tech.printbuddy.mobile.phone.data.store.EdgeAccessConfig
import tech.printbuddy.mobile.phone.data.store.PhoneStore
import tech.printbuddy.mobile.phone.data.store.ServerProfile
import tech.printbuddy.mobile.phone.data.store.StoredCredentials
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** Low-level HTTP exchange result used by `AuthRepository` for redirects and `Set-Cookie`. */
internal data class RawHttpResponse(
    val statusCode: Int,
    val body: String,
    val finalUrl: HttpUrl,
    val setCookies: List<String>,
    val contentType: String? = null,
)

/**
 * Authenticated OkHttp client for a single Printbuddy server.
 *
 * Security invariants:
 * - Strict TLS via [TlsFactory]; custom CA certificates are merged with system
 *   roots and certificate/hostname verification is never weakened.
 * - Automatic redirects are disabled on the underlying [OkHttpClient]. Requests
 *   carrying credentials or Cloudflare Access headers only follow same-origin
 *   redirects (max 5) so `CF-Access-Client-Secret`, `CF_Authorization`, and
 *   `X-API-Key` never leak to another host. HTTPS -> HTTP downgrades are never
 *   followed.
 * - Cloudflare Access headers are attached only when [EdgeAccessConfig.appliesTo]
 *   matches (HTTPS + exact host, port ignored), merging `CF_Authorization` into
 *   any existing `Cookie` header without clobbering `2fa_challenge`.
 * - Tokens, passwords, API keys, `CF_Authorization`, and `2fa_challenge` are
 *   never logged.
 */
class PrintbuddyApiClient internal constructor(
    rawBaseUrl: String,
    val authMode: AuthMode,
    private val store: PhoneStore?,
    initialCredentials: StoredCredentials,
    strictTlsConfig: Boolean,
    private val onEdgeRejected: ((host: String, isServiceToken: Boolean) -> Unit)? = null,
    private val onEdgeAccepted: ((host: String) -> Unit)? = null,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : Closeable {

    val baseUrl: String = ServerProfile.normalizeBaseUrl(rawBaseUrl).ifEmpty { rawBaseUrl.trimEnd('/') }
    private val baseHttpUrl: HttpUrl? = baseUrl.toHttpUrlOrNull()

    private val clientLock = Any()
    private val refreshLock = Mutex()
    private val snapshotSeq = AtomicLong(0L)

    @Volatile
    private var closed: Boolean = false

    @Volatile
    private var credsSnapshot: StoredCredentials = initialCredentials

    @Volatile
    private var currentJwt: String? = initialCredentials.jwt

    @Volatile
    private var baseClient: OkHttpClient = buildBaseClient(initialCredentials, strictTlsConfig)

    @Volatile
    private var mediaClient: OkHttpClient = buildMediaClient(baseClient)

    private val mediaTokenCache = TokenCache(ENDPOINT_MEDIA_TOKEN)
    private val cameraTokenCache = TokenCache(ENDPOINT_CAMERA_STREAM_TOKEN)
    private val wsTokenCache = TokenCache(ENDPOINT_WS_TOKEN)

    constructor(
        baseUrl: String,
        authMode: AuthMode,
        store: PhoneStore,
        onEdgeRejected: ((host: String, isServiceToken: Boolean) -> Unit)? = null,
        onEdgeAccepted: ((host: String) -> Unit)? = null,
    ) : this(
        rawBaseUrl = baseUrl,
        authMode = authMode,
        store = store,
        initialCredentials = store.loadCredentials(
            ServerProfile.normalizeBaseUrl(baseUrl).ifEmpty { baseUrl.trimEnd('/') },
        ),
        strictTlsConfig = false,
        onEdgeRejected = onEdgeRejected,
        onEdgeAccepted = onEdgeAccepted,
    )

    constructor(
        profile: ServerProfile,
        store: PhoneStore,
        onEdgeRejected: ((host: String, isServiceToken: Boolean) -> Unit)? = null,
        onEdgeAccepted: ((host: String) -> Unit)? = null,
    ) : this(
        baseUrl = profile.baseUrl,
        authMode = profile.authMode,
        store = store,
        onEdgeRejected = onEdgeRejected,
        onEdgeAccepted = onEdgeAccepted,
    )

    /** Strict-TLS [OkHttpClient] sharing this client's CA, mTLS, and connection pool. */
    val httpClient: OkHttpClient
        get() = baseClient

    /**
     * [OkHttpClient] for Coil 3 (`buildPrintbuddyImageLoader`) and media loads.
     * Injects Cloudflare Access headers and either `X-API-Key` ([AuthMode.API_KEY])
     * or `?token=` ([mediaToken] for [AuthMode.JWT]/[AuthMode.NONE]) on same-origin
     * requests, enforces same-origin redirects, and retries once on `401` (never
     * on `403`).
     */
    val mediaHttpClient: OkHttpClient
        get() = mediaClient

    /** Returns the media-authenticated [OkHttpClient] suitable for Coil 3. */
    fun buildMediaImageClient(): OkHttpClient = mediaClient

    /**
     * Reloads decrypted credentials from [PhoneStore], updates the active JWT,
     * clears cached mint tokens, and rebuilds the underlying [OkHttpClient] when
     * the custom CA or client certificate changed.
     */
    fun reloadCredentials() {
        val backingStore = store ?: return
        val fresh = backingStore.loadCredentials(baseUrl)
        var retired: OkHttpClient? = null
        synchronized(clientLock) {
            if (closed) return
            val prev = credsSnapshot
            val tlsChanged = fresh.ca != prev.ca || fresh.clientCert != prev.clientCert
            credsSnapshot = fresh
            currentJwt = fresh.jwt
            invalidateTokens()
            if (tlsChanged) {
                retired = baseClient
                val rebuilt = buildBaseClient(fresh, strictTlsConfig = false)
                baseClient = rebuilt
                mediaClient = buildMediaClient(rebuilt)
            }
        }
        retired?.let(::retireClient)
    }

    fun invalidateTokens() {
        mediaTokenCache.invalidate()
        cameraTokenCache.invalidate()
        wsTokenCache.invalidate()
    }

    fun invalidateMediaToken() {
        if (mediaTokenCache.isRouteAbsent) {
            cameraTokenCache.invalidate()
        }
        mediaTokenCache.invalidate()
    }

    fun invalidateCameraToken() {
        cameraTokenCache.invalidate()
    }

    fun invalidateWsToken() {
        wsTokenCache.invalidate()
    }

    /**
     * Resolves a server-relative media path (e.g. `"/api/v1/printers/1/cover"`)
     * against [baseUrl] without appending a token (for use with [mediaHttpClient]
     * so tokens stay out of image cache keys). Rejects protocol-relative URLs
     * starting with `//`.
     */
    fun mediaUrl(path: String): String = resolveMediaHttpUrl(path)?.toString().orEmpty()

    /**
     * Returns an authorized `(url, headers)` pair for media requests executed
     * outside [mediaHttpClient] (such as video playback or notification icons).
     *
     * Never attaches Printbuddy credentials to external origins or
     * protocol-relative (`//`) paths.
     */
    suspend fun authorizedMediaUrl(
        path: String,
        forceRefresh: Boolean = false,
    ): Pair<String, Map<String, String>> {
        val resolved = resolveMediaHttpUrl(path) ?: return "" to emptyMap()
        val sameOrigin = baseHttpUrl != null && isSameOrigin(resolved, baseHttpUrl)
        val headers = LinkedHashMap<String, String>()
        val edge = credsSnapshot.edge
        if (edge != null && edge.appliesTo(resolved.toString())) {
            headers.putAll(edge.headers)
        }
        if (!sameOrigin) return resolved.toString() to headers
        if (authMode == AuthMode.API_KEY) {
            credsSnapshot.apiKey?.takeIf { it.isNotEmpty() }?.let { headers["X-API-Key"] = it }
            return resolved.toString() to headers
        }
        val token = mediaToken(forceRefresh = forceRefresh)
        val finalUrl = if (!token.isNullOrEmpty()) {
            resolved.newBuilder().setQueryParameter("token", token).build()
        } else {
            resolved
        }
        return finalUrl.toString() to headers
    }

    /**
     * Mints and caches (55 min) the media query token.
     *
     * In [AuthMode.API_KEY] mode this returns `null` without calling
     * `/api/v1/auth/media-token`: the server mints a token with an empty
     * username for API keys that media routes then reject with `401`. Callers
     * must send `X-API-Key` directly instead.
     *
     * On `404`/`405` (server lacking the route), falls back to [cameraStreamToken].
     */
    suspend fun mediaToken(forceRefresh: Boolean = false): String? {
        if (authMode == AuthMode.API_KEY) return null
        val token = mediaTokenCache.get(forceRefresh = forceRefresh)
        if (token != null) return token
        return cameraStreamToken(forceRefresh = forceRefresh)
    }

    /** Mints and caches (55 min) the camera stream/snapshot query token. */
    suspend fun cameraStreamToken(forceRefresh: Boolean = false): String {
        val token = cameraTokenCache.get(forceRefresh = forceRefresh)
        if (token != null) return token
        val status = cameraTokenCache.routeAbsentStatus ?: 404
        throw ApiException(
            code = if (status == 405) ApiErrorCode.ROUTE_ABSENT else ApiErrorCode.NOT_FOUND,
            statusCode = status,
        )
    }

    /**
     * Mints and caches (55 min) the WebSocket handshake query token.
     * Returns `null` only when `/api/v1/auth/ws-token` returned `404`/`405`
     * (older server without the route), so transient failures throw and trigger
     * backoff rather than burning the one-shot JWT re-login.
     */
    suspend fun wsToken(forceRefresh: Boolean = false): String? =
        wsTokenCache.get(forceRefresh = forceRefresh)

    suspend fun get(
        path: String,
        query: Map<String, Any?>? = null,
        readTimeoutSeconds: Long? = null,
    ): String = executeString(
        path = path,
        method = "GET",
        query = query,
        body = null,
        readTimeoutSeconds = readTimeoutSeconds,
    )

    suspend fun post(
        path: String,
        jsonBody: String? = null,
        query: Map<String, Any?>? = null,
        readTimeoutSeconds: Long? = null,
    ): String = executeString(
        path = path,
        method = "POST",
        query = query,
        body = jsonBody?.toRequestBody(JSON_MEDIA) ?: EMPTY_BODY,
        readTimeoutSeconds = readTimeoutSeconds,
    )

    suspend fun put(
        path: String,
        jsonBody: String? = null,
        query: Map<String, Any?>? = null,
        readTimeoutSeconds: Long? = null,
    ): String = executeString(
        path = path,
        method = "PUT",
        query = query,
        body = jsonBody?.toRequestBody(JSON_MEDIA) ?: EMPTY_BODY,
        readTimeoutSeconds = readTimeoutSeconds,
    )

    suspend fun patch(
        path: String,
        jsonBody: String? = null,
        query: Map<String, Any?>? = null,
        readTimeoutSeconds: Long? = null,
    ): String = executeString(
        path = path,
        method = "PATCH",
        query = query,
        body = jsonBody?.toRequestBody(JSON_MEDIA) ?: EMPTY_BODY,
        readTimeoutSeconds = readTimeoutSeconds,
    )

    suspend fun delete(
        path: String,
        query: Map<String, Any?>? = null,
        jsonBody: String? = null,
        readTimeoutSeconds: Long? = null,
    ): String = executeString(
        path = path,
        method = "DELETE",
        query = query,
        body = jsonBody?.toRequestBody(JSON_MEDIA),
        readTimeoutSeconds = readTimeoutSeconds,
    )

    /** Uploads a file backed by [bytes] with write and read timeouts disabled. */
    suspend fun postMultipart(
        path: String,
        fieldName: String,
        fileName: String,
        contentType: String?,
        bytes: ByteArray,
        extraFields: Map<String, String> = emptyMap(),
        query: Map<String, Any?>? = null,
    ): String {
        val mediaType = resolveMediaType(contentType)
        return postMultipart(
            path = path,
            fieldName = fieldName,
            fileName = fileName,
            contentType = contentType,
            body = bytes.toRequestBody(mediaType),
            extraFields = extraFields,
            query = query,
        )
    }

    /**
     * Uploads a file from a streaming [RequestBody] (for large `.3mf`/`.gcode`
     * files without buffering the whole payload in RAM). Write and read timeouts
     * are disabled; one-shot bodies are not retried after a `401` JWT refresh.
     */
    suspend fun postMultipart(
        path: String,
        fieldName: String,
        fileName: String,
        @Suppress("UNUSED_PARAMETER") contentType: String? = null,
        body: RequestBody,
        extraFields: Map<String, String> = emptyMap(),
        query: Map<String, Any?>? = null,
    ): String {
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .apply {
                for ((k, v) in extraFields) {
                    addFormDataPart(k, v)
                }
                addFormDataPart(fieldName, fileName, body)
            }
            .build()
        return executeString(
            path = path,
            method = "POST",
            query = query,
            body = multipart,
            readTimeoutSeconds = 0L,
            writeTimeoutSeconds = 0L,
        )
    }

    /**
     * Streams a file upload directly from [inputStream] (closed when written)
     * without buffering it in memory. One-shot: not retried on `401`.
     */
    suspend fun postMultipart(
        path: String,
        fieldName: String,
        fileName: String,
        contentType: String?,
        inputStream: InputStream,
        contentLength: Long = -1L,
        extraFields: Map<String, String> = emptyMap(),
        query: Map<String, Any?>? = null,
    ): String {
        val mediaType = resolveMediaType(contentType)
        val streamingBody = object : RequestBody() {
            override fun contentType(): MediaType = mediaType
            override fun contentLength(): Long = if (contentLength >= 0L) contentLength else -1L
            override fun isOneShot(): Boolean = true
            override fun writeTo(sink: BufferedSink) {
                inputStream.use { stream ->
                    sink.writeAll(stream.source())
                }
            }
        }
        return postMultipart(
            path = path,
            fieldName = fieldName,
            fileName = fileName,
            contentType = contentType,
            body = streamingBody,
            extraFields = extraFields,
            query = query,
        )
    }

    /** Downloads a response body into memory, capped at [maxBytes]. */
    suspend fun getBytes(
        path: String,
        maxBytes: Int = DEFAULT_MAX_BYTES,
        query: Map<String, Any?>? = null,
        readTimeoutSeconds: Long? = null,
        useMediaAuth: Boolean = false,
    ): ByteArray {
        require(maxBytes > 0) { "maxBytes must be positive" }
        val out = ByteArrayOutputStream()
        if (useMediaAuth) {
            fetchMediaBytesInto(path, query, out, maxBytes.toLong(), readTimeoutSeconds, forceRefresh = false)
        } else {
            downloadToInternal(
                path = path,
                query = query,
                output = out,
                maxBytes = maxBytes.toLong(),
                readTimeoutSeconds = readTimeoutSeconds ?: DEFAULT_READ_TIMEOUT_S,
                onProgress = null,
                allowJwtRetry = true,
            )
        }
        return out.toByteArray()
    }

    /** Convenience wrapper for media endpoints (thumbnails, covers, finish photos). */
    suspend fun getMediaBytes(
        path: String,
        maxBytes: Int = DEFAULT_MAX_BYTES,
    ): ByteArray = getBytes(path = path, maxBytes = maxBytes, useMediaAuth = true)

    /** Streams a potentially large download into [output] with read timeout disabled. */
    suspend fun downloadTo(
        path: String,
        output: OutputStream,
        query: Map<String, Any?>? = null,
        maxBytes: Long = Long.MAX_VALUE,
        onProgress: ((bytesRead: Long, totalBytes: Long) -> Unit)? = null,
    ) {
        downloadToInternal(
            path = path,
            query = query,
            output = output,
            maxBytes = maxBytes,
            readTimeoutSeconds = 0L,
            onProgress = onProgress,
            allowJwtRetry = true,
        )
    }

    /**
     * Streams live MJPEG frames for [printerId] using [cameraStreamToken] and
     * Cloudflare Access edge headers only (no `Authorization` or `X-API-Key`).
     * Retries once on `401`, never on `403`, uses a 15 s read timeout, enforces
     * an 8 MiB per-frame cap via [MjpegFrameSplitter], and cancels the OkHttp
     * call promptly on coroutine cancellation.
     */
    suspend fun streamCamera(
        printerId: Int,
        onFrame: suspend (ByteArray) -> Unit,
    ) {
        streamCameraInternal(printerId, forceTokenRefresh = false, onFrame = onFrame)
    }

    /**
     * Fetches a single JPEG snapshot for [printerId] using [cameraStreamToken]
     * and Cloudflare Access edge headers only. Retries once on `401`, never on
     * `403`, and enforces an 8 MiB cap.
     */
    suspend fun fetchCameraSnapshot(printerId: Int): ByteArray =
        fetchCameraImageInternal(
            path = "/api/v1/printers/$printerId/camera/snapshot",
            cacheBust = true,
            forceTokenRefresh = false,
        )

    /**
     * Fetches a JPEG/PNG image from a camera-token-authenticated server-relative
     * [path] (such as plate-detection reference thumbnails) without leaking the
     * token into image cache keys. Retries once on `401`, never on `403`.
     */
    suspend fun fetchCameraImage(path: String): ByteArray =
        fetchCameraImageInternal(path = path, cacheBust = false, forceTokenRefresh = false)

    private suspend fun streamCameraInternal(
        printerId: Int,
        forceTokenRefresh: Boolean,
        onFrame: suspend (ByteArray) -> Unit,
    ) {
        val token = cameraStreamToken(forceRefresh = forceTokenRefresh)
        val httpUrl = buildUrl("/api/v1/printers/$printerId/camera/stream", null)
            .newBuilder()
            .setQueryParameter("token", token)
            .build()
        val edge = credsSnapshot.edge
        val reqBuilder = Request.Builder()
            .url(httpUrl)
            .header("Accept", "multipart/x-mixed-replace, image/jpeg, */*")
            .get()
        val sentEdge = applyEdgeHeaders(reqBuilder, httpUrl.toString(), edge)
        val streamClient = clientWithTimeouts(readTimeoutSeconds = CAMERA_STREAM_READ_TIMEOUT_S)
        val retryAfter401 = withContext(Dispatchers.IO) {
            val activeCall = AtomicReference<Call?>()
            val cancelled = AtomicBoolean(false)
            val cancelHandle = coroutineContext.job.invokeOnCompletion {
                cancelled.set(true)
                activeCall.get()?.cancel()
            }
            try {
                executeWithSafeRedirects(
                    callClient = streamClient,
                    initialRequest = reqBuilder.build(),
                    presentedEdge = if (sentEdge) edge else null,
                    hadSensitiveHeaders = true,
                    allowCrossOriginRedirects = false,
                    activeCall = activeCall,
                    cancelled = cancelled,
                ).use { resp ->
                    if (resp.code == 401 && !forceTokenRefresh) {
                        invalidateCameraToken()
                        return@withContext true
                    }
                    if (!resp.isSuccessful) {
                        throw ApiException.fromHttpStatus(resp.code, readBoundedErrorBody(resp))
                    }
                    val input = resp.body.byteStream()
                    val splitter = MjpegFrameSplitter(MjpegFrameSplitter.DEFAULT_MAX_FRAME_BYTES)
                    val buf = ByteArray(STREAM_BUFFER_BYTES)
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                coroutineContext.ensureActive()
                throw ApiException.fromThrowable(e)
            } finally {
                cancelHandle.dispose()
                activeCall.get()?.cancel()
            }
        }
        if (retryAfter401) {
            streamCameraInternal(printerId, forceTokenRefresh = true, onFrame = onFrame)
        }
    }

    private suspend fun fetchCameraImageInternal(
        path: String,
        cacheBust: Boolean,
        forceTokenRefresh: Boolean,
    ): ByteArray {
        val token = cameraStreamToken(forceRefresh = forceTokenRefresh)
        val urlBuilder = buildUrl(path, null)
            .newBuilder()
            .setQueryParameter("token", token)
        if (cacheBust) {
            urlBuilder.setQueryParameter("n", snapshotSeq.incrementAndGet().toString())
        }
        val httpUrl = urlBuilder.build()
        val edge = credsSnapshot.edge
        val reqBuilder = Request.Builder()
            .url(httpUrl)
            .header("Accept", "image/jpeg, */*")
            .get()
        val sentEdge = applyEdgeHeaders(reqBuilder, httpUrl.toString(), edge)
        val result: ByteArray? = withContext(Dispatchers.IO) {
            val activeCall = AtomicReference<Call?>()
            val cancelled = AtomicBoolean(false)
            val cancelHandle = coroutineContext.job.invokeOnCompletion {
                cancelled.set(true)
                activeCall.get()?.cancel()
            }
            try {
                executeWithSafeRedirects(
                    callClient = baseClient,
                    initialRequest = reqBuilder.build(),
                    presentedEdge = if (sentEdge) edge else null,
                    hadSensitiveHeaders = true,
                    allowCrossOriginRedirects = false,
                    activeCall = activeCall,
                    cancelled = cancelled,
                ).use { resp ->
                    if (resp.code == 401 && !forceTokenRefresh) {
                        invalidateCameraToken()
                        return@withContext null
                    }
                    if (!resp.isSuccessful) {
                        throw ApiException.fromHttpStatus(resp.code, readBoundedErrorBody(resp))
                    }
                    val out = ByteArrayOutputStream()
                    copyBounded(
                        resp = resp,
                        output = out,
                        maxBytes = MjpegFrameSplitter.DEFAULT_MAX_FRAME_BYTES.toLong(),
                        onProgress = null,
                        isActive = { coroutineContext.isActive },
                    )
                    val bytes = out.toByteArray()
                    if (bytes.isEmpty()) {
                        throw ApiException(ApiErrorCode.BAD_RESPONSE, detail = "Empty camera snapshot")
                    }
                    bytes
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                coroutineContext.ensureActive()
                throw ApiException.fromThrowable(e)
            } finally {
                cancelHandle.dispose()
                activeCall.get()?.cancel()
            }
        }
        return result ?: fetchCameraImageInternal(path = path, cacheBust = cacheBust, forceTokenRefresh = true)
    }

    private suspend fun fetchMediaBytesInto(
        path: String,
        query: Map<String, Any?>?,
        output: ByteArrayOutputStream,
        maxBytes: Long,
        readTimeoutSeconds: Long?,
        forceRefresh: Boolean,
    ) {
        val baseResolved = buildMediaUrlWithQuery(path, query)
        val sameOrigin = baseHttpUrl != null && isSameOrigin(baseResolved, baseHttpUrl)
        val url = if (sameOrigin && authMode != AuthMode.API_KEY) {
            val tok = mediaToken(forceRefresh = forceRefresh)
            if (!tok.isNullOrEmpty()) {
                baseResolved.newBuilder().setQueryParameter("token", tok).build()
            } else {
                baseResolved
            }
        } else {
            baseResolved
        }
        val reqBuilder = Request.Builder().url(url).get()
        var sensitive = sameOrigin && (authMode == AuthMode.API_KEY || url.queryParameter("token") != null)
        if (sameOrigin && authMode == AuthMode.API_KEY) {
            credsSnapshot.apiKey?.takeIf { it.isNotEmpty() }?.let { reqBuilder.header("X-API-Key", it) }
        }
        val edge = credsSnapshot.edge
        val sentEdge = applyEdgeHeaders(reqBuilder, url.toString(), edge)
        if (sentEdge) sensitive = true
        val callClient = clientWithTimeouts(readTimeoutSeconds = readTimeoutSeconds)
        val shouldRetry = withContext(Dispatchers.IO) {
            val activeCall = AtomicReference<Call?>()
            val cancelled = AtomicBoolean(false)
            val cancelHandle = coroutineContext.job.invokeOnCompletion {
                cancelled.set(true)
                activeCall.get()?.cancel()
            }
            try {
                executeWithSafeRedirects(
                    callClient = callClient,
                    initialRequest = reqBuilder.build(),
                    presentedEdge = if (sentEdge) edge else null,
                    hadSensitiveHeaders = sensitive,
                    allowCrossOriginRedirects = false,
                    activeCall = activeCall,
                    cancelled = cancelled,
                ).use { resp ->
                    if (resp.code == 401 && !forceRefresh && sameOrigin && authMode != AuthMode.API_KEY) {
                        invalidateMediaToken()
                        return@withContext true
                    }
                    if (!resp.isSuccessful) {
                        throw ApiException.fromHttpStatus(resp.code, readBoundedErrorBody(resp))
                    }
                    copyBounded(
                        resp = resp,
                        output = output,
                        maxBytes = maxBytes,
                        onProgress = null,
                        isActive = { coroutineContext.isActive },
                    )
                    false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                coroutineContext.ensureActive()
                throw ApiException.fromThrowable(e)
            } finally {
                cancelHandle.dispose()
                activeCall.get()?.cancel()
            }
        }
        if (shouldRetry) {
            output.reset()
            fetchMediaBytesInto(path, query, output, maxBytes, readTimeoutSeconds, forceRefresh = true)
        }
    }

    private suspend fun downloadToInternal(
        path: String,
        query: Map<String, Any?>?,
        output: OutputStream,
        maxBytes: Long,
        readTimeoutSeconds: Long,
        onProgress: ((bytesRead: Long, totalBytes: Long) -> Unit)?,
        allowJwtRetry: Boolean,
    ) {
        val url = buildUrl(path, query)
        val failedJwt = currentJwt
        val reqBuilder = Request.Builder().url(url).get()
        applyAuthHeaders(reqBuilder, failedJwt)
        val edge = credsSnapshot.edge
        val sentEdge = applyEdgeHeaders(reqBuilder, url.toString(), edge)
        val callClient = clientWithTimeouts(readTimeoutSeconds = readTimeoutSeconds)
        val unauthorizedBody: String? = withContext(Dispatchers.IO) {
            val activeCall = AtomicReference<Call?>()
            val cancelled = AtomicBoolean(false)
            val cancelHandle = coroutineContext.job.invokeOnCompletion {
                cancelled.set(true)
                activeCall.get()?.cancel()
            }
            try {
                executeWithSafeRedirects(
                    callClient = callClient,
                    initialRequest = reqBuilder.build(),
                    presentedEdge = if (sentEdge) edge else null,
                    hadSensitiveHeaders = authMode != AuthMode.NONE || sentEdge,
                    allowCrossOriginRedirects = false,
                    activeCall = activeCall,
                    cancelled = cancelled,
                ).use { resp ->
                    if (resp.code == 401 && allowJwtRetry && authMode == AuthMode.JWT) {
                        return@withContext readBoundedErrorBody(resp)
                    }
                    if (!resp.isSuccessful) {
                        throw ApiException.fromHttpStatus(resp.code, readBoundedErrorBody(resp))
                    }
                    copyBounded(
                        resp = resp,
                        output = output,
                        maxBytes = maxBytes,
                        onProgress = onProgress,
                        isActive = { coroutineContext.isActive },
                    )
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                coroutineContext.ensureActive()
                throw ApiException.fromThrowable(e)
            } finally {
                cancelHandle.dispose()
                activeCall.get()?.cancel()
            }
        }
        if (unauthorizedBody != null) {
            if (tryRefreshJwt(failedJwt)) {
                downloadToInternal(
                    path = path,
                    query = query,
                    output = output,
                    maxBytes = maxBytes,
                    readTimeoutSeconds = readTimeoutSeconds,
                    onProgress = onProgress,
                    allowJwtRetry = false,
                )
            } else if (hasRememberedLogin()) {
                throw unauthorizedOrUnreachableAfterRefresh()
            } else {
                throw ApiException.fromHttpStatus(401, unauthorizedBody)
            }
        }
    }

    private suspend fun executeString(
        path: String,
        method: String,
        query: Map<String, Any?>? = null,
        body: RequestBody? = null,
        readTimeoutSeconds: Long? = null,
        writeTimeoutSeconds: Long? = null,
    ): String {
        val raw = executeRaw(
            path = path,
            method = method,
            query = query,
            body = body,
            includeAuth = true,
            allowJwtRetry = body == null || !body.isOneShot(),
            readTimeoutSeconds = readTimeoutSeconds,
            writeTimeoutSeconds = writeTimeoutSeconds,
            throwOnHttpError = true,
        )
        return raw.body
    }

    internal suspend fun executeRaw(
        path: String,
        method: String,
        query: Map<String, Any?>? = null,
        body: RequestBody? = null,
        includeAuth: Boolean = true,
        allowJwtRetry: Boolean = includeAuth && (body == null || !body.isOneShot()),
        extraCookie: String? = null,
        allowCrossOriginRedirects: Boolean = false,
        readTimeoutSeconds: Long? = null,
        writeTimeoutSeconds: Long? = null,
        throwOnHttpError: Boolean = false,
    ): RawHttpResponse {
        val url = buildUrl(path, query)
        val attemptedJwt = if (includeAuth) currentJwt else null
        val reqBuilder = Request.Builder().url(url).method(method, body)
        if (includeAuth) {
            applyAuthHeaders(reqBuilder, attemptedJwt)
        }
        val edge = credsSnapshot.edge
        val sentEdge = applyEdgeHeaders(reqBuilder, url.toString(), edge, existingCookie = extraCookie)
        if (!sentEdge && !extraCookie.isNullOrBlank()) {
            reqBuilder.header("Cookie", extraCookie)
        }
        val sensitive = (includeAuth && authMode != AuthMode.NONE) ||
            sentEdge ||
            !extraCookie.isNullOrBlank()
        val callClient = clientWithTimeouts(
            readTimeoutSeconds = readTimeoutSeconds,
            writeTimeoutSeconds = writeTimeoutSeconds,
        )
        val result: RawHttpResponse = withContext(Dispatchers.IO) {
            val activeCall = AtomicReference<Call?>()
            val cancelled = AtomicBoolean(false)
            val cancelHandle = coroutineContext.job.invokeOnCompletion {
                cancelled.set(true)
                activeCall.get()?.cancel()
            }
            try {
                executeWithSafeRedirects(
                    callClient = callClient,
                    initialRequest = reqBuilder.build(),
                    presentedEdge = if (sentEdge) edge else null,
                    hadSensitiveHeaders = sensitive,
                    allowCrossOriginRedirects = allowCrossOriginRedirects && !sensitive,
                    activeCall = activeCall,
                    cancelled = cancelled,
                ).use { resp ->
                    val responseBody = if (resp.isSuccessful) {
                        resp.body.string()
                    } else {
                        readBoundedErrorBody(resp)
                    }
                    RawHttpResponse(
                        statusCode = resp.code,
                        body = responseBody,
                        finalUrl = resp.request.url,
                        setCookies = resp.headers("Set-Cookie"),
                        contentType = resp.header("Content-Type"),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                coroutineContext.ensureActive()
                throw ApiException.fromThrowable(e)
            } finally {
                cancelHandle.dispose()
                activeCall.get()?.cancel()
            }
        }

        if (result.statusCode == 401 && includeAuth && allowJwtRetry && authMode == AuthMode.JWT) {
            if (tryRefreshJwt(attemptedJwt)) {
                return executeRaw(
                    path = path,
                    method = method,
                    query = query,
                    body = body,
                    includeAuth = includeAuth,
                    allowJwtRetry = false,
                    extraCookie = extraCookie,
                    allowCrossOriginRedirects = allowCrossOriginRedirects,
                    readTimeoutSeconds = readTimeoutSeconds,
                    writeTimeoutSeconds = writeTimeoutSeconds,
                    throwOnHttpError = throwOnHttpError,
                )
            }
            if (hasRememberedLogin()) {
                throw unauthorizedOrUnreachableAfterRefresh()
            }
        }

        if (throwOnHttpError && result.statusCode !in 200..299) {
            throw ApiException.fromHttpStatus(result.statusCode, result.body)
        }
        return result
    }

    /**
     * Single-flight silent JWT re-login using remembered credentials.
     *
     * Clears remembered credentials only on `401` or `requires_2fa` (never on
     * `429`, `5xx`, network error, or Cloudflare Access rejection) so stale
     * passwords cannot burn the server's login rate limit while transient
     * outages never log the user out.
     */
    internal suspend fun tryRefreshJwt(failedJwt: String? = currentJwt): Boolean {
        if (authMode != AuthMode.JWT) return false
        val backingStore = store ?: return false
        return refreshLock.withLock {
            val latest = currentJwt
            if (!latest.isNullOrEmpty() && latest != failedJwt) {
                return@withLock true
            }
            val creds = credsSnapshot
            val user = creds.username?.takeIf { it.isNotEmpty() } ?: return@withLock false
            val pass = creds.password ?: return@withLock false
            val payload = JSONObject()
                .put("username", user)
                .put("password", pass)
                .toString()
                .toRequestBody(JSON_MEDIA)
            val resp = try {
                executeRaw(
                    path = ENDPOINT_LOGIN,
                    method = "POST",
                    body = payload,
                    includeAuth = false,
                    allowJwtRetry = false,
                    throwOnHttpError = false,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if (e.isEdgeAccessError) throw e
                return@withLock false
            }
            if (resp.statusCode == 401) {
                backingStore.clearRememberedLogin()
                synchronized(clientLock) {
                    credsSnapshot = credsSnapshot.copy(username = null, password = null)
                }
                return@withLock false
            }
            if (resp.statusCode !in 200..299) {
                return@withLock false
            }
            val obj = parseJsonObjectOrNull(resp.body) ?: return@withLock false
            if (!obj.isNull("requires_2fa") && obj.opt("requires_2fa") == true) {
                backingStore.clearRememberedLogin()
                synchronized(clientLock) {
                    credsSnapshot = credsSnapshot.copy(username = null, password = null)
                }
                return@withLock false
            }
            val token = (if (obj.isNull("access_token")) null else obj.opt("access_token") as? String)
                ?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@withLock false
            backingStore.updateJwt(token)
            synchronized(clientLock) {
                currentJwt = token
                credsSnapshot = credsSnapshot.copy(jwt = token)
            }
            invalidateTokens()
            true
        }
    }

    private fun hasRememberedLogin(): Boolean {
        val creds = credsSnapshot
        return !creds.username.isNullOrEmpty() && creds.password != null
    }

    private fun unauthorizedOrUnreachableAfterRefresh(): ApiException =
        if (hasRememberedLogin()) {
            ApiException(
                code = ApiErrorCode.NETWORK,
                detail = "Unable to refresh session",
            )
        } else {
            ApiException(
                code = ApiErrorCode.UNAUTHORIZED,
                statusCode = 401,
            )
        }

    internal fun activeJwt(): String? = currentJwt

    internal fun buildWebSocketRequest(wsToken: String?): Request {
        val urlBuilder = buildUrl(ENDPOINT_WS, null).newBuilder()
        if (!wsToken.isNullOrEmpty()) {
            urlBuilder.setQueryParameter("token", wsToken)
        }
        val httpUrl = urlBuilder.build()
        val reqBuilder = Request.Builder().url(httpUrl)
        applyAuthHeaders(reqBuilder, currentJwt)
        // EdgeAccessConfig.appliesTo checks "https"; OkHttp carries http/https HttpUrl
        // on the WebSocket upgrade request and maps https -> wss, so wss gets edge headers
        // while plain ws never does.
        applyEdgeHeaders(reqBuilder, httpUrl.toString(), credsSnapshot.edge)
        return reqBuilder.build()
    }

    internal fun notifyIfCloudflareRejected(response: Response?) {
        if (response == null) return
        val edge = credsSnapshot.edge
        val initialUrl = response.request.url
        val presented = edge?.takeIf { it.appliesTo(initialUrl.toString()) }
        detectCloudflareAccess(listOf(initialUrl), response, presented)
    }

    private fun applyAuthHeaders(builder: Request.Builder, jwt: String?) {
        when (authMode) {
            AuthMode.API_KEY -> {
                credsSnapshot.apiKey?.takeIf { it.isNotEmpty() }?.let {
                    builder.header("X-API-Key", it)
                }
            }
            AuthMode.JWT -> {
                jwt?.takeIf { it.isNotEmpty() }?.let {
                    builder.header("Authorization", "Bearer $it")
                }
            }
            AuthMode.NONE -> Unit
        }
    }

    private fun applyEdgeHeaders(
        builder: Request.Builder,
        url: String,
        edge: EdgeAccessConfig?,
        existingCookie: String? = null,
    ): Boolean {
        if (edge == null || !edge.appliesTo(url)) return false
        when (edge) {
            is EdgeAccessConfig.ServiceToken -> {
                builder.header(EdgeAccessConfig.HEADER_CLIENT_ID, edge.clientId)
                builder.header(EdgeAccessConfig.HEADER_CLIENT_SECRET, edge.clientSecret)
                if (!existingCookie.isNullOrBlank()) {
                    builder.header("Cookie", existingCookie)
                }
            }
            is EdgeAccessConfig.BrowserSession -> {
                val merged = mergeCookieHeaders(
                    existing = existingCookie,
                    EdgeAccessConfig.BrowserSession.COOKIE_NAME to edge.cookie,
                )
                builder.header("Cookie", merged)
            }
        }
        return true
    }

    private fun executeWithSafeRedirects(
        callClient: OkHttpClient,
        initialRequest: Request,
        presentedEdge: EdgeAccessConfig?,
        hadSensitiveHeaders: Boolean,
        allowCrossOriginRedirects: Boolean,
        activeCall: AtomicReference<Call?>,
        cancelled: AtomicBoolean,
    ): Response {
        val journey = ArrayList<HttpUrl>(MAX_REDIRECTS + 2).apply { add(initialRequest.url) }
        var currentReq = initialRequest
        var hops = 0
        while (true) {
            val call = callClient.newCall(currentReq)
            activeCall.set(call)
            if (cancelled.get()) {
                call.cancel()
                throw CancellationException()
            }
            val resp = call.execute()
            val nextReq = nextRedirectRequest(
                currentReq = currentReq,
                resp = resp,
                hops = hops,
                hadSensitiveHeaders = hadSensitiveHeaders,
                allowCrossOriginRedirects = allowCrossOriginRedirects,
            )
            if (nextReq == null) {
                val cfError = detectCloudflareAccess(journey, resp, presentedEdge)
                if (cfError != null) {
                    resp.close()
                    throw cfError
                }
                if (resp.code !in 300..399 &&
                    presentedEdge != null &&
                    presentedEdge.appliesTo(initialRequest.url.toString()) &&
                    presentedEdge == credsSnapshot.edge
                ) {
                    onEdgeAccepted?.invoke(presentedEdge.host)
                }
                return resp
            }
            resp.close()
            journey.add(nextReq.url)
            currentReq = nextReq
            hops++
        }
    }

    private fun nextRedirectRequest(
        currentReq: Request,
        resp: Response,
        hops: Int,
        hadSensitiveHeaders: Boolean,
        allowCrossOriginRedirects: Boolean,
    ): Request? {
        if (resp.code !in REDIRECT_STATUS_CODES || hops >= MAX_REDIRECTS) return null
        val locations = resp.headers("Location")
        if (locations.size != 1) return null
        val target = currentReq.url.resolve(locations[0]) ?: return null
        if (target.scheme != "http" && target.scheme != "https") return null
        // Never downgrade HTTPS -> HTTP automatically.
        if (currentReq.url.isHttps && !target.isHttps) return null
        // Never follow automatically into a Cloudflare Access team domain.
        if (isCloudflareSignIn(target)) return null
        val sameOrigin = isSameOrigin(currentReq.url, target)
        if (!sameOrigin && (!allowCrossOriginRedirects || hadSensitiveHeaders)) return null
        val preserveBody = resp.code == 307 || resp.code == 308
        if (preserveBody && currentReq.body?.isOneShot() == true) return null

        val builder = currentReq.newBuilder().url(target)
        val switchToGet = resp.code == 303 ||
            ((resp.code == 301 || resp.code == 302) &&
                currentReq.method != "GET" &&
                currentReq.method != "HEAD")
        if (switchToGet) {
            builder.method("GET", null)
            builder.removeHeader("Content-Type")
            builder.removeHeader("Content-Length")
            builder.removeHeader("Transfer-Encoding")
        }
        if (!sameOrigin) {
            builder.removeHeader("Authorization")
            builder.removeHeader("Cookie")
            builder.removeHeader("X-API-Key")
            builder.removeHeader(EdgeAccessConfig.HEADER_CLIENT_ID)
            builder.removeHeader(EdgeAccessConfig.HEADER_CLIENT_SECRET)
        }
        return builder.build()
    }

    private fun detectCloudflareAccess(
        journey: List<HttpUrl>,
        finalResponse: Response,
        presentedEdge: EdgeAccessConfig?,
    ): ApiException? {
        val start = journey.firstOrNull() ?: return null
        if (isCloudflareSignIn(start)) return null
        val full = ArrayList<HttpUrl>(journey.size + 1).apply { addAll(journey) }
        if (finalResponse.code in 300..399) {
            val locations = finalResponse.headers("Location")
            if (locations.size == 1) {
                full.last().resolve(locations[0])?.let(full::add)
            }
        }
        val teamIdx = full.indexOfFirst(::isCloudflareSignIn)
        if (teamIdx < 1) return null
        val sender = full[teamIdx - 1]
        if (sender.host.isEmpty()) return null
        if (full.last().host.equals(sender.host, ignoreCase = true)) return null
        val senderHost = sender.host.lowercase(Locale.US)
        val httpsPort = if (sender.isHttps) sender.port else 443
        val rejected = presentedEdge != null && presentedEdge.appliesTo(start.toString())
        if (rejected && presentedEdge == credsSnapshot.edge) {
            onEdgeRejected?.invoke(senderHost, presentedEdge is EdgeAccessConfig.ServiceToken)
        }
        return ApiException(
            code = if (rejected) ApiErrorCode.EDGE_ACCESS_REJECTED else ApiErrorCode.EDGE_ACCESS_REQUIRED,
            edgeHost = senderHost,
            edgeHttpsPort = httpsPort,
        )
    }

    private fun buildUrl(path: String, query: Map<String, Any?>?): HttpUrl {
        val normalizedPath = if (path.startsWith('/')) path else "/$path"
        val raw = "$baseUrl$normalizedPath"
        val parsed = try {
            raw.toHttpUrl()
        } catch (e: IllegalArgumentException) {
            throw ApiException(ApiErrorCode.BAD_REQUEST, detail = "Invalid request URL", cause = e)
        }
        if (query.isNullOrEmpty()) return parsed
        val builder = parsed.newBuilder()
        appendQueryParams(builder, query)
        return builder.build()
    }

    private fun buildMediaUrlWithQuery(path: String, query: Map<String, Any?>?): HttpUrl {
        val parsed = resolveMediaHttpUrl(path)
            ?: throw ApiException(ApiErrorCode.BAD_REQUEST, detail = "Invalid media URL")
        if (query.isNullOrEmpty()) return parsed
        val builder = parsed.newBuilder()
        appendQueryParams(builder, query)
        return builder.build()
    }

    private fun resolveMediaHttpUrl(path: String): HttpUrl? {
        val trimmed = path.trim()
        if (trimmed.isEmpty() ||
            trimmed.startsWith("//") ||
            trimmed.contains('\r') ||
            trimmed.contains('\n') ||
            trimmed.contains('\\')
        ) {
            return null
        }
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed.toHttpUrlOrNull()
        }
        val normalizedPath = if (trimmed.startsWith('/')) trimmed else "/$trimmed"
        return "$baseUrl$normalizedPath".toHttpUrlOrNull()
    }

    private fun clientWithTimeouts(
        readTimeoutSeconds: Long? = null,
        writeTimeoutSeconds: Long? = null,
    ): OkHttpClient {
        val current = baseClient
        if (readTimeoutSeconds == null && writeTimeoutSeconds == null) return current
        return current.newBuilder().apply {
            readTimeoutSeconds?.let { readTimeout(it, TimeUnit.SECONDS) }
            writeTimeoutSeconds?.let { writeTimeout(it, TimeUnit.SECONDS) }
        }.build()
    }

    override fun close() {
        val toClose = synchronized(clientLock) {
            if (closed) return
            closed = true
            invalidateTokens()
            baseClient
        }
        retireClient(toClose)
    }

    private fun buildMediaClient(parent: OkHttpClient): OkHttpClient =
        parent.newBuilder()
            .addInterceptor(MediaAuthInterceptor())
            .build()

    private inner class MediaAuthInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val original = chain.request()
            if (chain.call().isCanceled()) throw IOException("Canceled")
            val sameOrigin = baseHttpUrl != null && isSameOrigin(original.url, baseHttpUrl)
            val edge = credsSnapshot.edge
            val firstAttempt = buildMediaRequest(original, sameOrigin, edge, forceRefresh = false)
            if (chain.call().isCanceled()) throw IOException("Canceled")
            val firstResp = proceedWithRedirects(chain, firstAttempt, sameOrigin, edge)
            if (firstResp.code == 401 && sameOrigin && authMode != AuthMode.API_KEY) {
                firstResp.close()
                invalidateMediaToken()
                if (chain.call().isCanceled()) throw IOException("Canceled")
                val retryEdge = credsSnapshot.edge
                val retryAttempt = buildMediaRequest(original, sameOrigin, retryEdge, forceRefresh = true)
                if (chain.call().isCanceled()) throw IOException("Canceled")
                return proceedWithRedirects(chain, retryAttempt, sameOrigin, retryEdge)
            }
            return firstResp
        }

        private fun buildMediaRequest(
            original: Request,
            sameOrigin: Boolean,
            edge: EdgeAccessConfig?,
            forceRefresh: Boolean,
        ): Request {
            val builder = original.newBuilder()
            val existingCookies = original.headers("Cookie").joinToString("; ").takeIf { it.isNotBlank() }
            val sentEdge = applyEdgeHeaders(builder, original.url.toString(), edge, existingCookies)
            if (!sentEdge && existingCookies != null) {
                builder.header("Cookie", existingCookies)
            }
            if (sameOrigin) {
                if (authMode == AuthMode.API_KEY) {
                    credsSnapshot.apiKey?.takeIf { it.isNotEmpty() }?.let {
                        builder.header("X-API-Key", it)
                    }
                } else if (forceRefresh || original.url.queryParameter("token").isNullOrEmpty()) {
                    val token = try {
                        runBlocking(Dispatchers.IO) { mediaToken(forceRefresh = forceRefresh) }
                    } catch (e: CancellationException) {
                        throw IOException("Canceled", e)
                    } catch (e: ApiException) {
                        throw IOException(e.message ?: "Media authentication failed", e)
                    }
                    if (!token.isNullOrEmpty()) {
                        builder.url(original.url.newBuilder().setQueryParameter("token", token).build())
                    }
                }
            }
            return builder.build()
        }

        private fun proceedWithRedirects(
            chain: Interceptor.Chain,
            initial: Request,
            sameOriginAsServer: Boolean,
            edge: EdgeAccessConfig?,
        ): Response {
            val presentedEdge = edge?.takeIf { it.appliesTo(initial.url.toString()) }
            val sensitive = (sameOriginAsServer &&
                (authMode != AuthMode.NONE || initial.url.queryParameter("token") != null)) ||
                presentedEdge != null
            val journey = ArrayList<HttpUrl>(MAX_REDIRECTS + 2).apply { add(initial.url) }
            var current = initial
            var hops = 0
            while (true) {
                val resp = chain.proceed(current)
                val next = nextRedirectRequest(
                    currentReq = current,
                    resp = resp,
                    hops = hops,
                    hadSensitiveHeaders = sensitive,
                    allowCrossOriginRedirects = !sensitive,
                )
                if (next == null) {
                    val cfError = detectCloudflareAccess(journey, resp, presentedEdge)
                    if (cfError != null) {
                        resp.close()
                        throw IOException(cfError.message, cfError)
                    }
                    if (resp.code !in 300..399 &&
                        presentedEdge != null &&
                        presentedEdge == credsSnapshot.edge
                    ) {
                        onEdgeAccepted?.invoke(presentedEdge.host)
                    }
                    return resp
                }
                resp.close()
                if (chain.call().isCanceled()) throw IOException("Canceled")
                journey.add(next.url)
                current = next
                hops++
            }
        }
    }

    private data class TokenState(
        val token: String? = null,
        val expiresAtMs: Long = 0L,
        val routeAbsent: Boolean = false,
        val routeAbsentStatus: Int? = null,
        val generation: Long = 0L,
    ) {
        override fun toString(): String =
            "TokenState(hasToken=${token != null}, expiresAtMs=$expiresAtMs, routeAbsent=$routeAbsent, routeAbsentStatus=$routeAbsentStatus, generation=$generation)"
    }

    private inner class TokenCache(private val endpoint: String) {
        private val mutex = Mutex()
        private val stateRef = AtomicReference(TokenState())

        val isRouteAbsent: Boolean get() = stateRef.get().routeAbsent
        val routeAbsentStatus: Int? get() = stateRef.get().routeAbsentStatus

        fun invalidate() {
            while (true) {
                val cur = stateRef.get()
                if (stateRef.compareAndSet(cur, TokenState(generation = cur.generation + 1L))) {
                    return
                }
            }
        }

        suspend fun get(forceRefresh: Boolean): String? {
            val entry = stateRef.get()
            if (!forceRefresh) {
                if (entry.routeAbsent) return null
                if (entry.token != null && nowMs() < entry.expiresAtMs) return entry.token
            }
            return mutex.withLock {
                val current = stateRef.get()
                val now = nowMs()
                if (!forceRefresh) {
                    if (current.routeAbsent) return@withLock null
                    if (current.token != null && now < current.expiresAtMs) return@withLock current.token
                } else if (current.generation != entry.generation &&
                    current.token != null &&
                    now < current.expiresAtMs
                ) {
                    return@withLock current.token
                }
                val resp = executeRaw(
                    path = endpoint,
                    method = "POST",
                    body = EMPTY_BODY,
                    includeAuth = true,
                    allowJwtRetry = true,
                    throwOnHttpError = false,
                )
                if (resp.statusCode == 404 || resp.statusCode == 405) {
                    // Only latch route absence on a JSON FastAPI error body; reverse proxies
                    // (e.g. Traefik during a container restart) return plain-text/HTML 404s.
                    val isJson = resp.contentType?.lowercase(Locale.US)?.contains("json") == true &&
                        parseJsonObjectOrNull(resp.body) != null
                    if (isJson) {
                        stateRef.compareAndSet(
                            current,
                            TokenState(
                                routeAbsent = true,
                                routeAbsentStatus = resp.statusCode,
                                generation = current.generation + 1L,
                            ),
                        )
                        return@withLock null
                    }
                }
                if (resp.statusCode !in 200..299) {
                    throw ApiException.fromHttpStatus(resp.statusCode, resp.body)
                }
                val raw = resp.body
                val obj = parseJsonObjectOrNull(raw)
                val token = obj?.takeIf { !it.isNull("token") }
                    ?.let { it.opt("token") as? String }
                    ?.trim()?.takeIf { it.isNotEmpty() }
                    ?: throw ApiException(
                        code = ApiErrorCode.MALFORMED_RESPONSE,
                        detail = "Token response missing token field",
                    )
                val fresh = TokenState(
                    token = token,
                    expiresAtMs = nowMs() + TOKEN_TTL_MS,
                    generation = current.generation + 1L,
                )
                stateRef.compareAndSet(current, fresh)
                token
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 16 * 1024 * 1024
        const val DEFAULT_CONNECT_TIMEOUT_S = 8L
        const val DEFAULT_READ_TIMEOUT_S = 15L
        const val DEFAULT_WRITE_TIMEOUT_S = 15L
        const val CAMERA_STREAM_READ_TIMEOUT_S = 15L

        internal const val ENDPOINT_LOGIN = "/api/v1/auth/login"
        internal const val ENDPOINT_WS_TOKEN = "/api/v1/auth/ws-token"
        internal const val ENDPOINT_MEDIA_TOKEN = "/api/v1/auth/media-token"
        internal const val ENDPOINT_CAMERA_STREAM_TOKEN = "/api/v1/printers/camera/stream-token"
        internal const val ENDPOINT_WS = "/api/v1/ws"

        internal val JSON_MEDIA: MediaType = "application/json; charset=utf-8".toMediaType()
        internal val EMPTY_BODY: RequestBody = ByteArray(0).toRequestBody(null)

        private val OCTET_STREAM: MediaType = "application/octet-stream".toMediaType()
        private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
        private const val TOKEN_TTL_MS = 55L * 60_000L
        private const val MAX_REDIRECTS = 5
        private const val MAX_ERROR_BODY_BYTES = 64 * 1024
        private const val STREAM_BUFFER_BYTES = 16 * 1024
        private const val CLOUDFLARE_ACCESS_SUFFIX = ".cloudflareaccess.com"

        /**
         * Builds a standalone client for probing, sign-in, or API-key testing
         * before a [ServerProfile] is saved to [PhoneStore]. Throws immediately
         * if a supplied [ca] or [clientCert] cannot be parsed or unlocked.
         */
        fun forProbe(
            baseUrl: String,
            ca: CustomCaConfig? = null,
            clientCert: ClientCertConfig? = null,
            edge: EdgeAccessConfig? = null,
            apiKey: String? = null,
            jwt: String? = null,
            authMode: AuthMode = when {
                !apiKey.isNullOrEmpty() -> AuthMode.API_KEY
                !jwt.isNullOrEmpty() -> AuthMode.JWT
                else -> AuthMode.NONE
            },
            onEdgeRejected: ((host: String, isServiceToken: Boolean) -> Unit)? = null,
            onEdgeAccepted: ((host: String) -> Unit)? = null,
        ): PrintbuddyApiClient = PrintbuddyApiClient(
            rawBaseUrl = baseUrl,
            authMode = authMode,
            store = null,
            initialCredentials = StoredCredentials(
                apiKey = apiKey,
                jwt = jwt,
                ca = ca,
                clientCert = clientCert,
                edge = edge,
            ),
            strictTlsConfig = true,
            onEdgeRejected = onEdgeRejected,
            onEdgeAccepted = onEdgeAccepted,
        )

        /**
         * Merges [additions] (`name` to `value`) into an existing semicolon-separated
         * `Cookie` header, replacing any prior entries with the same cookie name
         * while preserving all other cookies (such as `2fa_challenge`).
         */
        fun mergeCookieHeaders(
            existing: String?,
            vararg additions: Pair<String, String>,
        ): String {
            val replacedNames = additions.map { it.first }.toSet()
            val pairs = ArrayList<String>()
            if (!existing.isNullOrBlank()) {
                for (raw in existing.split(';')) {
                    val part = raw.trim()
                    if (part.isEmpty()) continue
                    val eq = part.indexOf('=')
                    val name = if (eq > 0) part.substring(0, eq).trim() else ""
                    if (name !in replacedNames) pairs.add(part)
                }
            }
            for ((name, value) in additions) {
                pairs.add("$name=$value")
            }
            return pairs.joinToString("; ")
        }

        internal fun isCloudflareSignIn(url: HttpUrl): Boolean =
            url.host.lowercase(Locale.US).endsWith(CLOUDFLARE_ACCESS_SUFFIX)

        internal fun isSameOrigin(a: HttpUrl, b: HttpUrl): Boolean =
            a.scheme.equals(b.scheme, ignoreCase = true) &&
                a.host.equals(b.host, ignoreCase = true) &&
                a.port == b.port

        private fun buildBaseClient(
            creds: StoredCredentials,
            strictTlsConfig: Boolean,
        ): OkHttpClient {
            val baseBuilder = {
                OkHttpClient.Builder()
                    .connectTimeout(DEFAULT_CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
                    .readTimeout(DEFAULT_READ_TIMEOUT_S, TimeUnit.SECONDS)
                    .writeTimeout(DEFAULT_WRITE_TIMEOUT_S, TimeUnit.SECONDS)
                    .followRedirects(false)
                    .followSslRedirects(false)
            }
            val ca = creds.ca?.toTlsCustomCa()
            val cert = creds.clientCert?.toTlsClientCert()
            if (ca == null && cert == null) return baseBuilder().build()
            if (strictTlsConfig) {
                if (ca != null) {
                    try {
                        TlsFactory.buildTrustManager(ca)
                    } catch (e: Exception) {
                        throw ApiException(
                            code = ApiErrorCode.BAD_CERTIFICATE,
                            detail = "Invalid custom CA certificate",
                            cause = e,
                        )
                    }
                }
                if (cert != null) {
                    try {
                        TlsFactory.buildKeyManagers(cert)
                    } catch (e: Exception) {
                        throw ApiException(
                            code = ApiErrorCode.CLIENT_CERT_REFUSED,
                            detail = "Invalid client certificate or password",
                            cause = e,
                        )
                    }
                }
                return try {
                    TlsFactory.applyTls(baseBuilder(), ca, cert).build()
                } catch (e: Exception) {
                    throw ApiException(
                        code = ApiErrorCode.BAD_CERTIFICATE,
                        detail = "Invalid TLS certificate configuration",
                        cause = e,
                    )
                }
            }
            return try {
                TlsFactory.applyTls(baseBuilder(), ca, cert).build()
            } catch (_: Exception) {
                // Explicit fallback to strict platform TLS when a persisted custom
                // CA or client cert cannot be unlocked; never weakens verification.
                baseBuilder().build()
            }
        }

        internal fun retireClient(client: OkHttpClient) {
            val evict = Runnable {
                runCatching { client.connectionPool.evictAll() }
            }
            val executor = client.dispatcher.executorService
            val scheduled = try {
                if (!executor.isShutdown) {
                    executor.execute(evict)
                    true
                } else {
                    false
                }
            } catch (_: RejectedExecutionException) {
                false
            }
            runCatching { executor.shutdown() }
            if (!scheduled) {
                runCatching {
                    Thread(evict, "okhttp-evict").apply {
                        isDaemon = true
                        start()
                    }
                }
            }
        }

        private fun resolveMediaType(contentType: String?): MediaType =
            contentType?.trim()?.takeIf { it.isNotEmpty() }?.toMediaTypeOrNull() ?: OCTET_STREAM

        private fun appendQueryParams(builder: HttpUrl.Builder, query: Map<String, Any?>) {
            for ((key, value) in query) {
                when (value) {
                    null -> Unit
                    is Iterable<*> -> {
                        for (item in value) {
                            if (item != null) builder.addQueryParameter(key, item.toString())
                        }
                    }
                    is IntArray -> {
                        for (item in value) builder.addQueryParameter(key, item.toString())
                    }
                    is LongArray -> {
                        for (item in value) builder.addQueryParameter(key, item.toString())
                    }
                    is Array<*> -> {
                        for (item in value) {
                            if (item != null) builder.addQueryParameter(key, item.toString())
                        }
                    }
                    else -> builder.addQueryParameter(key, value.toString())
                }
            }
        }

        private fun readBoundedErrorBody(resp: Response): String = try {
            val input = resp.body.byteStream()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var total = 0
            while (total < MAX_ERROR_BODY_BYTES) {
                val want = minOf(buf.size, MAX_ERROR_BODY_BYTES - total)
                val read = input.read(buf, 0, want)
                if (read < 0) break
                out.write(buf, 0, read)
                total += read
            }
            String(out.toByteArray(), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }

        private fun copyBounded(
            resp: Response,
            output: OutputStream,
            maxBytes: Long,
            onProgress: ((bytesRead: Long, totalBytes: Long) -> Unit)?,
            isActive: () -> Boolean,
        ) {
            val declared = resp.body.contentLength()
            if (declared > maxBytes) {
                throw ApiException(ApiErrorCode.BAD_RESPONSE, detail = "Response exceeds size cap")
            }
            val input = resp.body.byteStream()
            val buf = ByteArray(STREAM_BUFFER_BYTES)
            var total = 0L
            while (true) {
                if (!isActive()) throw CancellationException()
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) {
                    throw ApiException(ApiErrorCode.BAD_RESPONSE, detail = "Response exceeds size cap")
                }
                output.write(buf, 0, read)
                onProgress?.invoke(total, declared)
            }
        }
    }
}
