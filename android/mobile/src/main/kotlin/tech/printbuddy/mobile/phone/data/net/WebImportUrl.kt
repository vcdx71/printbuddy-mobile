package tech.printbuddy.mobile.phone.data.net

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.ByteString.Companion.decodeBase64
import java.io.File
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URLDecoder
import java.util.Locale

/** Result of decoding a base64 `data:` URL into a temporary file on disk. */
data class DecodedDataUrl(
    val file: File,
    val mimeType: String,
    val byteCount: Long,
)

/** Reason a pasted or shared URL was rejected by [WebImportUrl]. */
enum class UrlRejectionReason {
    EMPTY,
    NO_URL,
    NOT_HTTPS,
    PRIVATE_HOST,
    SAME_SERVER_HOST,
    HAS_CREDENTIALS,
    INVALID,
}

/** Result of parsing and validating a user-supplied share/paste input. */
sealed interface ParsedImportUrl {
    data class Valid(val url: String) : ParsedImportUrl
    data class Rejected(val reason: UrlRejectionReason) : ParsedImportUrl
}

/**
 * Pure URL extraction, classification, safety validation, and filename sanitization
 * for MakerWorld and public-site web imports.
 */
object WebImportUrl {
    private const val MAKERWORLD_HOST = "makerworld.com"
    const val MAKERWORLD_HOME = "https://makerworld.com/"

    private val ANY_SCHEME_URL_RE = Regex("""(?<![a-zA-Z0-9+.-]:)https?://\S+""", RegexOption.IGNORE_CASE)
    private val DANGEROUS_SCHEME_RE = Regex("""^(?:javascript|data|blob|file|content|intent|vbscript|view-source):""", RegexOption.IGNORE_CASE)
    private val NON_HTTP_SCHEME_RE = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*:""")
    private val MODEL_PATH_RE = Regex("""/models/\d""")
    private val IPV4_LITERAL_RE = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""")
    private val TRAILING_PUNCT = setOf('.', ',', ';', ':', '!', '?', ']', '}', '>', '"', '\'')
    private val FILENAME_STAR_RE = Regex("""filename\*\s*=\s*(?:[^']*'[^']*'|"?)([^";\r\n]+)""", RegexOption.IGNORE_CASE)
    private val FILENAME_QUOTED_RE = Regex("""filename\s*=\s*"([^"\r\n]+)"""", RegexOption.IGNORE_CASE)
    private val FILENAME_BARE_RE = Regex("""filename\s*=\s*([^;\s"\r\n]+)""", RegexOption.IGNORE_CASE)
    private val UNSAFE_FILENAME_CHARS_RE = Regex("""[<>:"/\\|?*\u0000-\u001F]""")

    private val PRIVATE_HOST_SUFFIXES = listOf(
        ".localhost",
        ".local",
        ".internal",
        ".home.arpa",
        ".lan",
        ".home",
    )

    private val IMPORTABLE_EXTENSIONS = listOf(
        ".gcode.3mf",
        ".3mf",
        ".stl",
        ".gcode",
        ".obj",
        ".step",
        ".stp",
        ".zip",
    )

    /**
     * Extracts and validates an `https://` URL from arbitrary shared text (e.g. a
     * browser, Reddit, YouTube, or Bambu Handy share) or a pasted URL string.
     *
     * When multiple `https://` links appear in shared text, a MakerWorld model URL
     * is preferred over other links; otherwise the first valid `https://` link wins.
     */
    fun parseInput(
        raw: String?,
        serverBaseUrl: String? = null,
        allowPrivateHost: Boolean = false,
        allowHttp: Boolean = false,
    ): ParsedImportUrl {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return ParsedImportUrl.Rejected(UrlRejectionReason.EMPTY)
        if (DANGEROUS_SCHEME_RE.containsMatchIn(text)) {
            return ParsedImportUrl.Rejected(UrlRejectionReason.NOT_HTTPS)
        }

        val candidates = ANY_SCHEME_URL_RE.findAll(text)
            .map { stripTrailingPunctuation(it.value) }
            .filter { it.isNotEmpty() }
            .toList()

        if (candidates.isNotEmpty()) {
            val validHttps = ArrayList<String>()
            var firstRejection: UrlRejectionReason? = null
            for (candidate in candidates) {
                when (val checked = validateUrl(candidate, serverBaseUrl, allowPrivateHost, allowHttp)) {
                    is ParsedImportUrl.Valid -> validHttps.add(checked.url)
                    is ParsedImportUrl.Rejected -> if (firstRejection == null) firstRejection = checked.reason
                }
            }
            if (validHttps.isNotEmpty()) {
                val preferred = validHttps.firstOrNull(::isMakerWorldModelUrl) ?: validHttps.first()
                return ParsedImportUrl.Valid(preferred)
            }
            return ParsedImportUrl.Rejected(firstRejection ?: UrlRejectionReason.INVALID)
        }

        // Reject explicit non-HTTP schemes like javascript:, file:, content:, data:, blob:.
        if (NON_HTTP_SCHEME_RE.containsMatchIn(text)) {
            return ParsedImportUrl.Rejected(UrlRejectionReason.NOT_HTTPS)
        }

        // Single scheme-less host/path token (e.g. "makerworld.com/en/models/123").
        if (!text.any(Char::isWhitespace) && '.' in text) {
            return validateUrl("https://$text", serverBaseUrl, allowPrivateHost, allowHttp)
        }

        return ParsedImportUrl.Rejected(UrlRejectionReason.NO_URL)
    }

    /** Validates a single URL string against HTTPS, credential, server-host, and public-host rules. */
    fun validateUrl(
        candidate: String,
        serverBaseUrl: String? = null,
        allowPrivateHost: Boolean = false,
        allowHttp: Boolean = false,
    ): ParsedImportUrl {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty()) return ParsedImportUrl.Rejected(UrlRejectionReason.EMPTY)
        val parsed = trimmed.toHttpUrlOrNull() ?: return ParsedImportUrl.Rejected(UrlRejectionReason.INVALID)
        if (!parsed.isHttps && !(allowHttp && parsed.scheme.equals("http", ignoreCase = true))) {
            return ParsedImportUrl.Rejected(UrlRejectionReason.NOT_HTTPS)
        }
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            return ParsedImportUrl.Rejected(UrlRejectionReason.HAS_CREDENTIALS)
        }
        if (serverBaseUrl != null && isSameHost(parsed, serverBaseUrl)) {
            return ParsedImportUrl.Rejected(UrlRejectionReason.SAME_SERVER_HOST)
        }
        if (!allowPrivateHost && isPrivateOrLocalHost(parsed.host)) {
            return ParsedImportUrl.Rejected(UrlRejectionReason.PRIVATE_HOST)
        }
        return ParsedImportUrl.Valid(parsed.toString())
    }

    /** True when [url] is an HTTPS page on `makerworld.com` (or a subdomain). */
    fun isMakerWorldHost(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps) return false
        val host = parsed.host.lowercase(Locale.US)
        return host == MAKERWORLD_HOST || host.endsWith(".$MAKERWORLD_HOST")
    }

    /** True when [url] is an HTTPS MakerWorld model page (`/models/<id>`). */
    fun isMakerWorldModelUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps) return false
        val host = parsed.host.lowercase(Locale.US)
        val matchesHost = host == MAKERWORLD_HOST || host.endsWith(".$MAKERWORLD_HOST")
        return matchesHost && MODEL_PATH_RE.containsMatchIn(parsed.encodedPath)
    }

    /** True when [filename] ends with a supported Printbuddy 3D model or ZIP extension. */
    fun isImportableModelFilename(filename: String): Boolean {
        val lower = filename.trim().lowercase(Locale.US)
        return IMPORTABLE_EXTENSIONS.any { lower.endsWith(it) && lower.length > it.length }
    }

    /** True when [filename] ends with `.zip`. */
    fun isZipFilename(filename: String): Boolean =
        filename.trim().lowercase(Locale.US).endsWith(".zip")

    /** True when [url]'s final path segment has a supported model or ZIP extension. */
    fun isDirectModelUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        val last = parsed.pathSegments.lastOrNull()?.takeIf { it.isNotBlank() } ?: return false
        return isImportableModelFilename(last)
    }

    /** True when [url] targets the same host as [serverBaseUrl]. */
    fun isSameServerHost(url: String, serverBaseUrl: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        return isSameHost(parsed, serverBaseUrl)
    }

    private fun isSameHost(parsed: HttpUrl, serverBaseUrl: String): Boolean {
        val server = serverBaseUrl.trim().toHttpUrlOrNull() ?: return false
        return parsed.host.equals(server.host, ignoreCase = true)
    }

    /** True when [host] refers to localhost, a LAN/private suffix, single-label name, or non-public IP literal. */
    fun isPrivateOrLocalHost(host: String): Boolean {
        val cleaned = host.trim().trimEnd('.').removeSurrounding("[", "]").lowercase(Locale.US)
        if (cleaned.isEmpty()) return true
        if (cleaned == "localhost" || PRIVATE_HOST_SUFFIXES.any { cleaned.endsWith(it) }) return true

        val isIpLiteral = ':' in cleaned || IPV4_LITERAL_RE.matches(cleaned)
        if (isIpLiteral) {
            val addr = runCatching { InetAddress.getByName(cleaned) }.getOrNull() ?: return true
            return !isPublicAddress(addr)
        }
        return '.' !in cleaned
    }

    /** True when [addr] is a globally routable public IPv4 or IPv6 address. */
    fun isPublicAddress(addr: InetAddress): Boolean {
        if (addr.isAnyLocalAddress ||
            addr.isLoopbackAddress ||
            addr.isLinkLocalAddress ||
            addr.isSiteLocalAddress ||
            addr.isMulticastAddress
        ) {
            return false
        }
        return when (addr) {
            is Inet4Address -> isPublicIpv4(addr.address)
            is Inet6Address -> isPublicIpv6(addr.address)
            else -> false
        }
    }

    private fun isPublicIpv4(b: ByteArray): Boolean {
        if (b.size != 4) return false
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        val b2 = b[2].toInt() and 0xFF
        return when {
            b0 == 0 -> false // 0.0.0.0/8
            b0 == 10 -> false // 10.0.0.0/8
            b0 == 100 && (b1 in 64..127) -> false // 100.64.0.0/10 (CGNAT)
            b0 == 127 -> false // 127.0.0.0/8
            b0 == 169 && b1 == 254 -> false // 169.254.0.0/16
            b0 == 172 && (b1 in 16..31) -> false // 172.16.0.0/12
            b0 == 192 && b1 == 0 && b2 == 0 -> false // 192.0.0.0/24
            b0 == 192 && b1 == 0 && b2 == 2 -> false // 192.0.2.0/24
            b0 == 192 && b1 == 168 -> false // 192.168.0.0/16
            b0 == 198 && (b1 == 18 || b1 == 19) -> false // 198.18.0.0/15
            b0 == 198 && b1 == 51 && b2 == 100 -> false // 198.51.100.0/24
            b0 == 203 && b1 == 0 && b2 == 113 -> false // 203.0.113.0/24
            b0 >= 224 -> false // multicast & reserved
            else -> true
        }
    }

    private fun isPublicIpv6(b: ByteArray): Boolean {
        if (b.size != 16) return false
        val b0 = b[0].toInt() and 0xFF
        val b1 = b[1].toInt() and 0xFF
        if ((b0 and 0xFE) == 0xFC) return false // fc00::/7 (ULA)
        if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return false // fe80::/10
        if (b0 == 0xFF) return false // ff00::/8
        // IPv4-mapped ::ffff:0:0/96
        val isV4Mapped = (0..9).all { b[it] == 0.toByte() } &&
            b[10] == 0xFF.toByte() && b[11] == 0xFF.toByte()
        if (isV4Mapped) return isPublicIpv4(b.copyOfRange(12, 16))
        // NAT64 well-known prefix 64:ff9b::/96
        val isNat64 = b0 == 0x00 && b1 == 0x64 &&
            (b[2].toInt() and 0xFF) == 0xFF && (b[3].toInt() and 0xFF) == 0x9B &&
            (4..11).all { b[it] == 0.toByte() }
        if (isNat64) return isPublicIpv4(b.copyOfRange(12, 16))
        // Documentation 2001:db8::/32
        if (b0 == 0x20 && b1 == 0x01 && (b[2].toInt() and 0xFF) == 0x0D && (b[3].toInt() and 0xFF) == 0xB8) {
            return false
        }
        return true
    }

    /**
     * Derives a safe, FAT32-friendly filename from `Content-Disposition`, the URL
     * path, and optional MIME type. Strips directory segments and unsafe characters.
     */
    fun filenameFromUrlOrDisposition(
        url: String,
        contentDisposition: String? = null,
        mimeType: String? = null,
    ): String {
        val fromDisp = parseContentDispositionFilename(contentDisposition)
        val fromUrl = url.toHttpUrlOrNull()?.pathSegments?.lastOrNull()?.takeIf { it.isNotBlank() }
        return sanitizeFilename(fromDisp ?: fromUrl ?: "model", mimeType = mimeType, decodePercent = true)
    }

    /**
     * Sanitizes a caller-supplied filename (e.g. from SAF `DISPLAY_NAME`) by
     * stripping path separators and unsafe characters, appending a known
     * model/ZIP extension from [mimeType] when needed.
     */
    fun sanitizeFilename(
        rawName: String,
        mimeType: String? = null,
        decodePercent: Boolean = false,
    ): String {
        val decoded = if (decodePercent) decodePercentSafe(rawName) else rawName
        val base = decoded.substringAfterLast('/').substringAfterLast('\\')
        var cleaned = UNSAFE_FILENAME_CHARS_RE.replace(base, "_").trim().trimStart('.')
        while (cleaned.contains("..")) cleaned = cleaned.replace("..", ".")
        if (cleaned.isEmpty()) cleaned = "model"

        if (!isImportableModelFilename(cleaned)) {
            val ext = extensionForMime(mimeType)
            if (ext != null && !cleaned.lowercase(Locale.US).endsWith(ext)) {
                cleaned = "$cleaned$ext"
            }
        }
        return cleaned.take(180)
    }

    /** True when [contentType] identifies an HTML document rather than a downloadable file. */
    fun isHtmlContentType(contentType: String?): Boolean {
        val base = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.US) ?: return false
        return base == "text/html" || base == "application/xhtml+xml"
    }

    /**
     * Validates a base64 `data:` URL and streams its decoded bytes into a newly
     * created temp file inside [cacheDir], enforcing [maxBytes] and rejecting HTML.
     * Caller owns deleting [DecodedDataUrl.file] on success.
     */
    fun writeDataUrlToTempFile(
        raw: String,
        cacheDir: File,
        maxBytes: Long = PublicFileDownloader.DEFAULT_MAX_BYTES,
    ): DecodedDataUrl {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("data:", ignoreCase = true)) {
            throw PublicDownloadException("Unsupported in-browser download.")
        }
        val comma = trimmed.indexOf(',')
        if (comma < 0) {
            throw PublicDownloadException("Malformed in-browser download.")
        }
        val header = trimmed.substring(5, comma).trim()
        val params = header.split(';').map { it.trim() }
        val isBase64 = params.lastOrNull()?.equals("base64", ignoreCase = true) == true
        if (!isBase64) {
            throw PublicDownloadException("Only base64 in-browser downloads are supported.")
        }
        val rawMime = params.firstOrNull()?.takeIf { it.isNotEmpty() && !it.equals("base64", ignoreCase = true) }
        val mimeType = rawMime?.lowercase(Locale.US) ?: "application/octet-stream"
        if (isHtmlContentType(mimeType)) {
            throw PublicDownloadException("This link returned a webpage instead of a downloadable file.")
        }

        val payloadRaw = trimmed.substring(comma + 1)
        val payload = if ('%' in payloadRaw) decodePercentSafe(payloadRaw) else payloadRaw
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val target = File.createTempFile("web-data-", ".tmp", cacheDir)
        var totalWritten = 0L
        try {
            FileOutputStream(target).use { out ->
                // Strip whitespace into 64 KiB base64-aligned blocks (multiple of 4) to avoid doubling RAM.
                val block = StringBuilder(DATA_URL_B64_BLOCK)
                var sawPadding = false
                fun flushBlock() {
                    if (block.isEmpty()) return
                    val decoded = block.toString().decodeBase64()
                        ?: throw PublicDownloadException("Malformed in-browser download data.")
                    val nextTotal = totalWritten + decoded.size
                    if (nextTotal > maxBytes) {
                        throw PublicDownloadException(
                            "File exceeds the ${formatBytes(maxBytes)} download limit.",
                        )
                    }
                    decoded.write(out)
                    totalWritten = nextTotal
                    block.setLength(0)
                }
                for (i in 0 until payload.length) {
                    val ch = payload[i]
                    if (ch.isWhitespace()) continue
                    if (sawPadding && ch != '=') {
                        throw PublicDownloadException("Malformed in-browser download data.")
                    }
                    block.append(ch)
                    if (ch == '=') sawPadding = true
                    if (block.length == DATA_URL_B64_BLOCK) flushBlock()
                }
                flushBlock()
            }
            if (totalWritten == 0L) {
                throw PublicDownloadException("Downloaded file is empty.")
            }
            return DecodedDataUrl(file = target, mimeType = mimeType, byteCount = totalWritten)
        } catch (t: Throwable) {
            target.delete()
            if (t is PublicDownloadException) throw t
            throw PublicDownloadException(t.message ?: "Failed to decode download.", t)
        }
    }

    private const val DATA_URL_B64_BLOCK = 64 * 1024

    private fun parseContentDispositionFilename(header: String?): String? {
        if (header.isNullOrBlank()) return null
        val star = FILENAME_STAR_RE.find(header)?.groupValues?.getOrNull(1)?.trim()?.trim('"')
        if (!star.isNullOrBlank()) return star
        val quoted = FILENAME_QUOTED_RE.find(header)?.groupValues?.getOrNull(1)?.trim()
        if (!quoted.isNullOrBlank()) return quoted
        val bare = FILENAME_BARE_RE.find(header)?.groupValues?.getOrNull(1)?.trim()
        return bare?.takeIf { it.isNotBlank() }
    }

    private fun decodePercentSafe(value: String): String = try {
        // Preserve literal '+' characters (URLDecoder turns '+' into spaces).
        URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        value
    }

    private fun extensionForMime(mimeType: String?): String? {
        val base = mimeType?.substringBefore(';')?.trim()?.lowercase(Locale.US) ?: return null
        return when (base) {
            "model/3mf", "application/vnd.ms-package.3dmanufacturing-3dmodel+xml" -> ".3mf"
            "model/stl", "application/sla", "application/vnd.ms-pki.stl" -> ".stl"
            "text/x.gcode", "text/x-gcode", "application/x-gcode" -> ".gcode"
            "application/zip", "application/x-zip-compressed" -> ".zip"
            "model/obj" -> ".obj"
            "model/step", "application/step" -> ".step"
            else -> null
        }
    }

    private fun stripTrailingPunctuation(token: String): String {
        var end = token.length
        while (end > 0) {
            val ch = token[end - 1]
            if (ch in TRAILING_PUNCT) {
                end--
            } else if (ch == ')') {
                val slice = token.substring(0, end)
                if (slice.count { it == ')' } > slice.count { it == '(' }) end-- else break
            } else {
                break
            }
        }
        return token.substring(0, end)
    }

    fun rejectionMessage(reason: UrlRejectionReason): String = when (reason) {
        UrlRejectionReason.EMPTY -> "Enter or paste a URL to import."
        UrlRejectionReason.NO_URL -> "No URL was found in the shared text."
        UrlRejectionReason.NOT_HTTPS -> "Only HTTPS URLs are supported for web import."
        UrlRejectionReason.PRIVATE_HOST -> "Only public websites can be imported."
        UrlRejectionReason.SAME_SERVER_HOST -> "That link points to your Printbuddy server."
        UrlRejectionReason.HAS_CREDENTIALS -> "URLs containing embedded usernames or passwords are not supported."
        UrlRejectionReason.INVALID -> "That doesn't look like a valid URL."
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return ""
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        }
    }
}
