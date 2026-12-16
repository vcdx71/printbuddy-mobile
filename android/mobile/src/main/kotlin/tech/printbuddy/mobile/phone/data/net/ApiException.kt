package tech.printbuddy.mobile.phone.data.net

import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import java.util.Locale
import javax.net.ssl.SSLPeerUnverifiedException

/**
 * UI-independent error codes for Printbuddy REST, WebSocket, and auth calls.
 * Callers map these (plus [ApiException.statusCode] and [ApiException.detail])
 * to localized UI text without introducing a `net -> ui` dependency.
 */
enum class ApiErrorCode {
    UNAUTHORIZED,
    FORBIDDEN,
    NOT_FOUND,
    ROUTE_ABSENT,
    TOO_MANY_ATTEMPTS,
    BAD_REQUEST,
    CONFLICT,
    BAD_RESPONSE,
    MALFORMED_RESPONSE,
    NETWORK,
    CANCELLED,
    EDGE_ACCESS_REQUIRED,
    EDGE_ACCESS_REJECTED,
    BAD_CERTIFICATE,
    CLIENT_CERT_REFUSED,
    NOT_PRINTBUDDY,
}

/** Parsed FastAPI error payload (`{"detail": ...}`). */
data class ParsedFastApiError(
    val message: String? = null,
    val code: String? = null,
    val rawDetail: String? = null,
)

/**
 * Typed failure thrown by [PrintbuddyApiClient] and `AuthRepository`.
 *
 * Never contains credentials, tokens, API keys, or cookies.
 */
open class ApiException(
    val code: ApiErrorCode,
    val statusCode: Int? = null,
    val detail: String? = null,
    cause: Throwable? = null,
    val detailCode: String? = null,
    val rawDetail: String? = null,
    val edgeHost: String? = null,
    val edgeHttpsPort: Int? = null,
) : Exception(buildMessage(code, statusCode, detail), cause) {

    /**
     * `true` when the server rejected the route as absent. FastAPI's SPA
     * catch-all (`@app.get("/{full_path:path}")`) turns unknown non-`GET`
     * routes into `405` (`Match.PARTIAL`) instead of `404`.
     */
    val isRouteAbsent: Boolean
        get() = code == ApiErrorCode.ROUTE_ABSENT ||
            code == ApiErrorCode.NOT_FOUND ||
            statusCode == 404 ||
            statusCode == 405

    val isUnauthorized: Boolean
        get() = code == ApiErrorCode.UNAUTHORIZED || statusCode == 401

    val isForbidden: Boolean
        get() = code == ApiErrorCode.FORBIDDEN || statusCode == 403

    val isAuthError: Boolean
        get() = isUnauthorized || isForbidden

    val isEdgeAccessError: Boolean
        get() = code == ApiErrorCode.EDGE_ACCESS_REQUIRED ||
            code == ApiErrorCode.EDGE_ACCESS_REJECTED

    /**
     * Matches Printbuddy's `403` when an API key's owner account was
     * deactivated or deleted (`resolve_apikey_owner`), which affects every
     * route rather than a single missing permission.
     */
    val isApiKeyOwnerDisabled: Boolean
        get() {
            val text = detail?.lowercase(Locale.US) ?: return false
            return text.contains("api key owner") &&
                (text.contains("deactivated") || text.contains("no longer exists"))
        }

    /**
     * Matches `401` on `/api/v1/auth/2fa/verify` indicating an expired or
     * spent pre-auth token (or missing `2fa_challenge` cookie binding) rather
     * than a mistyped verification code.
     */
    val isTwoFactorChallengeExpired: Boolean
        get() = isUnauthorized &&
            detail?.contains("pre-auth", ignoreCase = true) == true

    /** Wire error identifier used by phone-to-watch RPC responses. */
    fun toWearErrorCode(): String = when (code) {
        ApiErrorCode.UNAUTHORIZED -> "unauthorized"
        ApiErrorCode.FORBIDDEN -> "forbidden"
        ApiErrorCode.NOT_FOUND -> "notFound"
        ApiErrorCode.ROUTE_ABSENT -> "routeAbsent"
        ApiErrorCode.TOO_MANY_ATTEMPTS -> "tooManyAttempts"
        ApiErrorCode.BAD_REQUEST -> "badRequest"
        ApiErrorCode.CONFLICT -> "conflict"
        ApiErrorCode.NETWORK,
        ApiErrorCode.BAD_CERTIFICATE,
        ApiErrorCode.CLIENT_CERT_REFUSED,
        ApiErrorCode.EDGE_ACCESS_REQUIRED,
        ApiErrorCode.EDGE_ACCESS_REJECTED,
        -> "network"
        ApiErrorCode.CANCELLED -> "cancelled"
        ApiErrorCode.BAD_RESPONSE,
        ApiErrorCode.MALFORMED_RESPONSE,
        ApiErrorCode.NOT_PRINTBUDDY,
        -> "badResponse"
    }

    override fun toString(): String = buildString {
        append("ApiException(")
        append(code)
        if (statusCode != null) {
            append(", status=")
            append(statusCode)
        }
        if (detailCode != null) {
            append(", detailCode=")
            append(detailCode)
        }
        if (detail != null) {
            append(", detail=")
            append(detail)
        }
        if (edgeHost != null) {
            append(", edgeHost=")
            append(edgeHost)
        }
        append(')')
    }

    companion object {
        private const val MAX_RAW_DETAIL_CHARS = 4096

        private val CLIENT_CERT_ALERTS = listOf(
            "ALERT_CERTIFICATE_REQUIRED",
            "ALERT_UNKNOWN_CA",
            "ALERT_BAD_CERTIFICATE",
            "ALERT_CERTIFICATE_EXPIRED",
            "ALERT_CERTIFICATE_REVOKED",
            "ALERT_CERTIFICATE_UNKNOWN",
            "ALERT_UNSUPPORTED_CERTIFICATE",
        )

        private val NGINX_CLIENT_CERT_PAGES = listOf(
            "No required SSL certificate was sent",
            "The SSL certificate error",
        )

        private val SECRET_QUERY_OR_COOKIE = Regex(
            """(?i)\b(token|oidc_token|pre_auth_token|api_key|apikey|password|access_token|CF_Authorization|2fa_challenge)=[^&\s;,"']+""",
        )

        fun fromHttpStatus(
            statusCode: Int,
            responseBody: String? = null,
        ): ApiException {
            if (statusCode == 400 && responseBody != null &&
                NGINX_CLIENT_CERT_PAGES.any { responseBody.contains(it) }
            ) {
                return ApiException(
                    code = ApiErrorCode.CLIENT_CERT_REFUSED,
                    statusCode = statusCode,
                )
            }
            val parsed = parseFastApiError(responseBody)
            val code = when (statusCode) {
                400, 422 -> ApiErrorCode.BAD_REQUEST
                401 -> ApiErrorCode.UNAUTHORIZED
                403 -> ApiErrorCode.FORBIDDEN
                404 -> ApiErrorCode.NOT_FOUND
                405 -> ApiErrorCode.ROUTE_ABSENT
                409 -> ApiErrorCode.CONFLICT
                429 -> ApiErrorCode.TOO_MANY_ATTEMPTS
                else -> ApiErrorCode.BAD_RESPONSE
            }
            return ApiException(
                code = code,
                statusCode = statusCode,
                detail = parsed.message,
                detailCode = parsed.code,
                rawDetail = parsed.rawDetail,
            )
        }

        /**
         * Extracts `detail` from a FastAPI error body supporting string, object
         * (`{"code": "...", "message": "..."}`), and Pydantic validation array
         * (`[{"msg": "..."}]`) shapes.
         */
        fun parseFastApiError(responseBody: String?): ParsedFastApiError {
            if (responseBody.isNullOrBlank()) return ParsedFastApiError()
            val trimmed = responseBody.trim()
            if (!trimmed.startsWith('{')) return ParsedFastApiError()
            val obj = try {
                JSONObject(trimmed)
            } catch (_: Exception) {
                return ParsedFastApiError()
            }
            if (obj.isNull("detail")) return ParsedFastApiError()
            val detail: Any = obj.opt("detail") ?: return ParsedFastApiError()
            return when (detail) {
                is String -> {
                    val clean = detail.trim().takeIf { it.isNotEmpty() }
                    ParsedFastApiError(message = clean, rawDetail = clean?.take(MAX_RAW_DETAIL_CHARS))
                }
                is JSONObject -> {
                    val errCode = (if (detail.isNull("code")) null else detail.opt("code") as? String)
                        ?.trim()?.takeIf { it.isNotEmpty() }
                    val msg = (if (detail.isNull("message")) null else detail.opt("message") as? String)
                        ?.trim()?.takeIf { it.isNotEmpty() }
                        ?: errCode
                    ParsedFastApiError(
                        message = msg,
                        code = errCode,
                        rawDetail = detail.toString().take(MAX_RAW_DETAIL_CHARS),
                    )
                }
                is JSONArray -> {
                    val messages = ArrayList<String>()
                    for (i in 0 until detail.length()) {
                        val item = detail.optJSONObject(i) ?: continue
                        val rawMsg = if (item.isNull("msg")) null else item.opt("msg") as? String
                        val cleaned = rawMsg?.removePrefix("Value error, ")?.trim()
                        if (!cleaned.isNullOrEmpty()) messages.add(cleaned)
                    }
                    ParsedFastApiError(
                        message = messages.takeIf { it.isNotEmpty() }?.joinToString("\n"),
                        rawDetail = detail.toString().take(MAX_RAW_DETAIL_CHARS),
                    )
                }
                else -> ParsedFastApiError()
            }
        }

        internal fun fromThrowable(error: Throwable): ApiException {
            if (error is CancellationException) throw error
            if (error is ApiException) return error
            var cur: Throwable? = error
            var depth = 0
            while (cur != null && depth < 12) {
                if (cur is ApiException) return cur
                val msg = cur.message.orEmpty()
                if (CLIENT_CERT_ALERTS.any { msg.contains(it) }) {
                    return ApiException(
                        code = ApiErrorCode.CLIENT_CERT_REFUSED,
                        cause = error,
                    )
                }
                cur = cur.cause
                depth++
            }
            cur = error
            depth = 0
            while (cur != null && depth < 12) {
                if (cur is CertPathValidatorException ||
                    cur is CertificateException ||
                    cur is SSLPeerUnverifiedException ||
                    cur.message.orEmpty().contains("CERTIFICATE_VERIFY_FAILED")
                ) {
                    return ApiException(
                        code = ApiErrorCode.BAD_CERTIFICATE,
                        cause = error,
                    )
                }
                cur = cur.cause
                depth++
            }
            return ApiException(
                code = ApiErrorCode.NETWORK,
                detail = error.message?.let(::redactSecrets)?.takeIf { it.isNotBlank() },
                cause = error,
            )
        }

        internal fun redactSecrets(text: String): String =
            SECRET_QUERY_OR_COOKIE.replace(text, "$1=[redacted]")

        private fun buildMessage(
            code: ApiErrorCode,
            statusCode: Int?,
            detail: String?,
        ): String = buildString {
            append(code.name)
            if (statusCode != null) {
                append(" (HTTP ")
                append(statusCode)
                append(')')
            }
            if (!detail.isNullOrBlank()) {
                append(": ")
                append(detail)
            }
        }
    }
}
