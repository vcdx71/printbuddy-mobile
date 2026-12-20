package tech.printbuddy.mobile.phone.data.net

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import tech.printbuddy.mobile.phone.data.store.ServerProfile
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/** Source format of a parsed QR code or deep-link pairing payload. */
enum class PairingSource {
    /** `printbuddy://pair?server=<url>&key=<apiKey>` */
    PAIR_URI,

    /** `printbuddy://config?v=1&url=<url>&key=<apiKey>` */
    CONFIG_URI,

    /** Plain `http://` or `https://` server URL scanned from a QR code (no key). */
    SERVER_URL,
}

/**
 * Validated server connection payload extracted from a Printbuddy pairing QR
 * code or `printbuddy://` deep link.
 *
 * [toString] deliberately redacts [apiKey] so secrets never leak to logs.
 */
data class PairingPayload(
    val serverUrl: String,
    val apiKey: String? = null,
    val source: PairingSource,
) {
    val isHttps: Boolean
        get() = serverUrl.startsWith("https://", ignoreCase = true)

    val hostDisplay: String
        get() = try {
            val parsed = serverUrl.toHttpUrlOrNull()
            if (parsed == null) {
                serverUrl
            } else {
                val defaultPort = if (parsed.isHttps) 443 else 80
                if (parsed.port != defaultPort) "${parsed.host}:${parsed.port}" else parsed.host
            }
        } catch (_: Exception) {
            serverUrl
        }

    val isLoopbackHost: Boolean
        get() {
            val host = serverUrl.toHttpUrlOrNull()?.host?.lowercase(Locale.US)?.trimEnd('.') ?: return false
            return host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "[::1]"
        }

    override fun toString(): String =
        "PairingPayload(serverUrl=$serverUrl, hasApiKey=${!apiKey.isNullOrEmpty()}, source=$source)"
}

/** Result of parsing a raw QR code string or `printbuddy://` deep link. */
sealed interface PairingParseResult {
    data class Valid(val payload: PairingPayload) : PairingParseResult
    data class Invalid(val message: String) : PairingParseResult
}

/**
 * Pure parser and validator for Printbuddy QR pairing payloads and deep links:
 * - `printbuddy://pair?server=<url>&key=<apiKey>` (Settings → Mobile)
 * - `printbuddy://config?v=1&url=<url>&key=<apiKey>` (Settings → API Keys)
 * - Optional bare `http://` / `https://` server URLs when [allowBareServerUrl]
 *   is enabled (pre-fills the server address on Setup without credentials).
 *
 * Enforces strict scheme (`http`/`https`), non-empty host, no embedded URL
 * credentials (`user:pass@`), and control-character-free API keys.
 */
object PairingPayloadParser {
    private const val MAX_INPUT_CHARS = 4_096
    private const val MAX_API_KEY_CHARS = 512

    fun parse(
        raw: String?,
        allowBareServerUrl: Boolean = false,
    ): PairingParseResult {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            return PairingParseResult.Invalid("QR code is empty.")
        }
        if (trimmed.length > MAX_INPUT_CHARS) {
            return PairingParseResult.Invalid("QR code payload is too large.")
        }

        if (trimmed.startsWith("printbuddy://", ignoreCase = true)) {
            return parsePrintbuddyUri(trimmed)
        }

        if (allowBareServerUrl &&
            (trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true))
        ) {
            val validated = validateServerUrl(trimmed)
                ?: return PairingParseResult.Invalid("QR code does not contain a valid server URL.")
            return PairingParseResult.Valid(
                PairingPayload(
                    serverUrl = validated,
                    apiKey = null,
                    source = PairingSource.SERVER_URL,
                ),
            )
        }

        return PairingParseResult.Invalid(
            "Not a Printbuddy pairing QR code. Scan the QR code from Printbuddy Settings → Mobile or API Keys.",
        )
    }

    private fun parsePrintbuddyUri(raw: String): PairingParseResult {
        val uri = try {
            URI(raw)
        } catch (_: Exception) {
            return PairingParseResult.Invalid("Malformed Printbuddy pairing link.")
        }
        if (!uri.scheme.equals("printbuddy", ignoreCase = true)) {
            return PairingParseResult.Invalid("Not a Printbuddy pairing link.")
        }

        val host = uri.host?.lowercase(Locale.US).orEmpty()
        val params = parseQueryParams(uri.rawQuery)

        return when (host) {
            "pair" -> {
                val rawServer = params["server"] ?: params["url"]
                val serverUrl = validateServerUrl(rawServer)
                    ?: return PairingParseResult.Invalid("Pairing QR code is missing a valid http(s) server URL.")
                val apiKey = validateApiKey(params["key"])
                    ?: return PairingParseResult.Invalid("Pairing QR code is missing a valid API key.")
                PairingParseResult.Valid(
                    PairingPayload(
                        serverUrl = serverUrl,
                        apiKey = apiKey,
                        source = PairingSource.PAIR_URI,
                    ),
                )
            }
            "config" -> {
                val version = params["v"]?.trim()
                if (!version.isNullOrEmpty() && version != "1") {
                    return PairingParseResult.Invalid(
                        "Unsupported pairing QR version ($version). Update Printbuddy Mobile.",
                    )
                }
                val rawServer = params["url"] ?: params["server"]
                val serverUrl = validateServerUrl(rawServer)
                    ?: return PairingParseResult.Invalid("Config QR code is missing a valid http(s) server URL.")
                val apiKey = validateApiKey(params["key"])
                    ?: return PairingParseResult.Invalid("Config QR code is missing a valid API key.")
                PairingParseResult.Valid(
                    PairingPayload(
                        serverUrl = serverUrl,
                        apiKey = apiKey,
                        source = PairingSource.CONFIG_URI,
                    ),
                )
            }
            else -> PairingParseResult.Invalid("Unsupported Printbuddy link action.")
        }
    }

    private fun validateServerUrl(raw: String?): String? {
        val candidate = raw?.trim().orEmpty()
        if (candidate.isEmpty()) return null
        if (!candidate.startsWith("http://", ignoreCase = true) &&
            !candidate.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }
        val parsed = candidate.toHttpUrlOrNull() ?: return null
        if (parsed.host.isEmpty()) return null
        if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
        val normalized = ServerProfile.normalizeBaseUrl(parsed.toString())
        val recheck = normalized.toHttpUrlOrNull() ?: return null
        if (recheck.host.isEmpty()) return null
        return normalized
    }

    private fun validateApiKey(raw: String?): String? {
        val key = raw?.trim().orEmpty()
        if (key.isEmpty() || key.length > MAX_API_KEY_CHARS) return null
        if (key.any { it.isISOControl() || it.isWhitespace() }) return null
        return key
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrEmpty()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        for (part in rawQuery.split('&')) {
            if (part.isEmpty()) continue
            val eq = part.indexOf('=')
            val rawKey = if (eq >= 0) part.substring(0, eq) else part
            val rawVal = if (eq >= 0) part.substring(eq + 1) else ""
            val key = decodeComponent(rawKey) ?: continue
            val value = decodeComponent(rawVal) ?: continue
            if (key.isNotEmpty() && key !in result) {
                result[key] = value
            }
        }
        return result
    }

    private fun decodeComponent(value: String): String? = try {
        // Preserve literal '+' characters (encodeURIComponent encodes spaces as %20, not '+').
        URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        null
    }
}
