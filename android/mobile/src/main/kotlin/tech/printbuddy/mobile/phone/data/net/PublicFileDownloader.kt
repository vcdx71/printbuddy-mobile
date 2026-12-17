package tech.printbuddy.mobile.phone.data.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** Metadata returned by a lightweight `HEAD` probe of a public URL. */
data class PublicFileProbe(
    val finalUrl: String,
    val filename: String,
    val contentType: String?,
    val contentLength: Long,
    val isHtml: Boolean,
)

/** Result of streaming a public URL into a temporary cache file. */
data class DownloadedPublicFile(
    val file: File,
    val filename: String,
    val contentType: String?,
    val byteCount: Long,
    val finalUrl: String,
)

/** User-facing failure from [PublicFileDownloader]. */
class PublicDownloadException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Isolated OkHttp client for downloading user-selected files from public HTTPS
 * websites before streaming them to Printbuddy's Library.
 *
 * Security invariants:
 * - Completely separate from [PrintbuddyApiClient]: uses only system TLS roots
 *   (no custom CA, no client cert) and never attaches Printbuddy `Authorization`,
 *   `X-API-Key`, or `CF-Access-*` headers.
 * - Automatic redirects are disabled; every hop (max 5) is validated via
 *   [WebImportUrl.validateUrl] (HTTPS-only, no embedded credentials, never the
 *   Printbuddy server host, no private/local hostname).
 * - Custom [Dns] rejects any resolved non-public [InetAddress] (blocks DNS
 *   rebinding to loopback/RFC 1918/link-local/CGNAT addresses).
 * - An optional WebView `Cookie` header passed for a captured download is sent
 *   **only** to the initial host and stripped on any cross-host redirect.
 * - Streams to a temp file capped at [maxBytes] (default 250 MiB); deletes the
 *   temp file on any error or cancellation.
 */
class PublicFileDownloader internal constructor(
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val allowPrivateForTest: Boolean = false,
    private val allowHttpForTest: Boolean = false,
) : Closeable {

    constructor() : this(
        maxBytes = DEFAULT_MAX_BYTES,
        allowPrivateForTest = false,
        allowHttpForTest = false,
    )

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .dns(
            if (allowPrivateForTest) {
                Dns.SYSTEM
            } else {
                Dns { hostname ->
                    val resolved = Dns.SYSTEM.lookup(hostname)
                    val publicOnly = resolved.filter(WebImportUrl::isPublicAddress)
                    if (publicOnly.isEmpty()) {
                        throw PublicDownloadException("Blocked connection to a private or local network address.")
                    }
                    publicOnly
                }
            },
        )
        .build()

    /** Sends a `HEAD` request to inspect filename, MIME type, and size. */
    suspend fun probe(
        url: String,
        serverBaseUrl: String? = null,
    ): PublicFileProbe = withContext(Dispatchers.IO) {
        val resp = executeFollowingSafeRedirects(
            initialUrl = url,
            method = "HEAD",
            serverBaseUrl = serverBaseUrl,
            cookieHeader = null,
            userAgent = null,
        )
        resp.use { r ->
            if (!r.isSuccessful) {
                throw PublicDownloadException("Server responded with HTTP ${r.code}.")
            }
            val finalUrl = r.request.url.toString()
            val contentType = r.header("Content-Type")
            val contentLength = r.header("Content-Length")?.trim()?.toLongOrNull() ?: -1L
            val filename = WebImportUrl.filenameFromUrlOrDisposition(
                url = finalUrl,
                contentDisposition = r.header("Content-Disposition"),
                mimeType = contentType,
            )
            PublicFileProbe(
                finalUrl = finalUrl,
                filename = filename,
                contentType = contentType,
                contentLength = contentLength,
                isHtml = WebImportUrl.isHtmlContentType(contentType),
            )
        }
    }

    /**
     * Streams [url] into a newly created temp file inside [cacheDir].
     * Caller owns deleting [DownloadedPublicFile.file] once uploaded.
     */
    suspend fun downloadToTempFile(
        url: String,
        cacheDir: File,
        serverBaseUrl: String? = null,
        suggestedFilename: String? = null,
        cookieHeader: String? = null,
        userAgent: String? = null,
        onProgress: (bytesRead: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): DownloadedPublicFile = withContext(Dispatchers.IO) {
        val resp = executeFollowingSafeRedirects(
            initialUrl = url,
            method = "GET",
            serverBaseUrl = serverBaseUrl,
            cookieHeader = cookieHeader,
            userAgent = userAgent,
        )
        var tempFile: File? = null
        try {
            resp.use { r ->
                if (!r.isSuccessful) {
                    throw PublicDownloadException("Download failed (HTTP ${r.code}).")
                }
                val contentType = r.header("Content-Type")
                if (WebImportUrl.isHtmlContentType(contentType)) {
                    throw PublicDownloadException(
                        "This link returned a webpage instead of a downloadable file. Open it in the browser to download.",
                    )
                }
                val declaredLength = r.header("Content-Length")?.trim()?.toLongOrNull() ?: -1L
                if (declaredLength > maxBytes) {
                    throw PublicDownloadException(
                        "File exceeds the ${WebImportUrl.formatBytes(maxBytes)} download limit.",
                    )
                }
                val finalUrl = r.request.url.toString()
                val resolvedName = WebImportUrl.filenameFromUrlOrDisposition(
                    url = finalUrl,
                    contentDisposition = r.header("Content-Disposition"),
                    mimeType = contentType,
                ).let { fromResp ->
                    val preferred = suggestedFilename?.trim()?.takeIf { it.isNotEmpty() }
                    if (preferred != null &&
                        WebImportUrl.isImportableModelFilename(preferred) &&
                        !WebImportUrl.isImportableModelFilename(fromResp)
                    ) {
                        preferred
                    } else {
                        fromResp
                    }
                }

                if (!cacheDir.exists()) cacheDir.mkdirs()
                val target = File.createTempFile("web-import-", ".tmp", cacheDir)
                tempFile = target

                val input = r.body.byteStream()
                var totalRead = 0L
                var lastReported = 0L
                val buf = ByteArray(BUFFER_BYTES)
                FileOutputStream(target).use { out ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read < 0) break
                        totalRead += read
                        if (totalRead > maxBytes) {
                            throw PublicDownloadException(
                                "File exceeds the ${WebImportUrl.formatBytes(maxBytes)} download limit.",
                            )
                        }
                        out.write(buf, 0, read)
                        if (totalRead - lastReported >= PROGRESS_STEP_BYTES) {
                            lastReported = totalRead
                            onProgress(totalRead, declaredLength)
                        }
                    }
                }
                if (totalRead == 0L) {
                    throw PublicDownloadException("Downloaded file is empty.")
                }
                onProgress(totalRead, declaredLength)
                val finished = DownloadedPublicFile(
                    file = target,
                    filename = resolvedName,
                    contentType = contentType?.substringBefore(';')?.trim(),
                    byteCount = totalRead,
                    finalUrl = finalUrl,
                )
                tempFile = null
                finished
            }
        } catch (t: Throwable) {
            tempFile?.delete()
            if (t is PublicDownloadException) throw t
            coroutineContext.ensureActive()
            throw PublicDownloadException(t.message ?: "Download failed.", t)
        }
    }

    private suspend fun executeFollowingSafeRedirects(
        initialUrl: String,
        method: String,
        serverBaseUrl: String?,
        cookieHeader: String?,
        userAgent: String?,
    ): Response {
        var currentUrl = when (
            val checked = WebImportUrl.validateUrl(
                candidate = initialUrl,
                serverBaseUrl = serverBaseUrl,
                allowPrivateHost = allowPrivateForTest,
                allowHttp = allowHttpForTest,
            )
        ) {
            is ParsedImportUrl.Valid -> checked.url
            is ParsedImportUrl.Rejected -> throw PublicDownloadException(WebImportUrl.rejectionMessage(checked.reason))
        }
        val initialHost = currentUrl.toHttpUrlOrNull()?.host.orEmpty()
        var currentMethod = method
        val trimmedCookie = cookieHeader?.trim()?.takeIf { it.isNotEmpty() }
        val trimmedUa = userAgent?.trim()?.takeIf { it.isNotEmpty() }

        for (hop in 0..MAX_REDIRECTS) {
            coroutineContext.ensureActive()
            val parsed = currentUrl.toHttpUrlOrNull()
                ?: throw PublicDownloadException("Invalid URL.")
            val sameInitialHost = parsed.host.equals(initialHost, ignoreCase = true)
            val reqBuilder = Request.Builder()
                .url(parsed)
                .method(currentMethod, null)
            if (trimmedCookie != null && sameInitialHost) {
                reqBuilder.header("Cookie", trimmedCookie)
            }
            if (trimmedUa != null) {
                reqBuilder.header("User-Agent", trimmedUa)
            }
            val call = client.newCall(reqBuilder.build())
            val cancelHandle = coroutineContext.job.invokeOnCompletion { call.cancel() }
            val resp = try {
                call.execute()
            } finally {
                cancelHandle.dispose()
            }

            if (resp.code !in REDIRECT_CODES) {
                return resp
            }
            val location = resp.header("Location")
            resp.close()
            if (location.isNullOrBlank()) {
                throw PublicDownloadException("Redirect response was missing a Location header.")
            }
            if (hop == MAX_REDIRECTS) {
                throw PublicDownloadException("Too many redirects while fetching file.")
            }
            val resolved = parsed.resolve(location)?.toString()
                ?: throw PublicDownloadException("Redirect target was not a valid URL.")
            currentUrl = when (
                val checked = WebImportUrl.validateUrl(
                    candidate = resolved,
                    serverBaseUrl = serverBaseUrl,
                    allowPrivateHost = allowPrivateForTest,
                    allowHttp = allowHttpForTest,
                )
            ) {
                is ParsedImportUrl.Valid -> checked.url
                is ParsedImportUrl.Rejected -> throw PublicDownloadException(WebImportUrl.rejectionMessage(checked.reason))
            }
            if (resp.code == 303 && currentMethod != "HEAD") {
                currentMethod = "GET"
            }
        }
        throw PublicDownloadException("Too many redirects while fetching file.")
    }

    override fun close() {
        // Retire connection pool off the main thread (avoids NetworkOnMainThreadException on SSLSocket.close).
        PrintbuddyApiClient.retireClient(client)
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 250L * 1024L * 1024L
        private const val MAX_REDIRECTS = 5
        private const val BUFFER_BYTES = 32 * 1024
        private const val PROGRESS_STEP_BYTES = 64L * 1024L
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
