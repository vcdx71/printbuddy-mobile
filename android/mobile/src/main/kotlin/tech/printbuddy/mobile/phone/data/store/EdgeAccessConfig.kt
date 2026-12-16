package tech.printbuddy.mobile.phone.data.store

import kotlinx.serialization.Serializable
import okio.ByteString.Companion.decodeBase64
import org.json.JSONObject
import tech.printbuddy.mobile.phone.data.net.ClientCert
import tech.printbuddy.mobile.phone.data.net.CustomCa
import java.net.URI
import java.util.Locale

/** Custom CA PEM bundle merged alongside Android's system trust anchors. */
@Serializable
data class CustomCaConfig(
    val name: String,
    val pem: String,
) {
    fun toTlsCustomCa(): CustomCa = CustomCa(name = name, pem = pem)

    fun toJson(): JSONObject = JSONObject().apply {
        put("name", name)
        put("pem", pem)
    }

    override fun toString(): String = "CustomCaConfig(name=$name)"

    companion object {
        const val MAX_BYTES = 64 * 1024

        fun fromJson(obj: JSONObject): CustomCaConfig? {
            val name = obj.optNonBlankString("name") ?: return null
            val pem = obj.optNonBlankString("pem") ?: return null
            if (pem.toByteArray(Charsets.UTF_8).size > MAX_BYTES) return null
            return CustomCaConfig(name = name, pem = pem)
        }
    }
}

/** Base64-encoded PKCS#12 client certificate used for mutual TLS. */
@Serializable
data class ClientCertConfig(
    val name: String,
    val dataBase64: String,
    val password: String,
) {
    fun toTlsClientCert(): ClientCert = ClientCert(
        name = name,
        pkcs12Base64 = dataBase64,
        password = password,
    )

    override fun toString(): String = "ClientCertConfig(name=$name)"

    companion object {
        const val MAX_BYTES = 64 * 1024
    }
}

/**
 * Cloudflare Access edge credential stored strictly encrypted and scoped to a
 * single HTTPS host (port ignored). Never sent over plain HTTP or to other hosts.
 */
sealed interface EdgeAccessConfig {
    val host: String
    val headers: Map<String, String>

    /**
     * Strict HTTPS scheme and case-insensitive exact host match (port ignored).
     * Returns `false` for malformed URLs, blank hosts, or non-HTTPS schemes.
     */
    fun appliesTo(url: String): Boolean {
        val expectedHost = host.trim()
        if (expectedHost.isEmpty()) return false
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return false
        }
        val actualHost = uri.host?.trim()
        if (actualHost.isNullOrEmpty()) return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            actualHost.equals(expectedHost, ignoreCase = true)
    }

    fun toJson(): JSONObject

    fun toJsonString(): String = toJson().toString()

    data class ServiceToken(
        override val host: String,
        val clientId: String,
        val clientSecret: String,
    ) : EdgeAccessConfig {
        override val headers: Map<String, String>
            get() = mapOf(
                HEADER_CLIENT_ID to clientId,
                HEADER_CLIENT_SECRET to clientSecret,
            )

        override fun toJson(): JSONObject = JSONObject().apply {
            put("kind", KIND_SERVICE_TOKEN)
            put("host", host.trim().lowercase(Locale.US))
            put("clientId", clientId)
            put("clientSecret", clientSecret)
        }

        override fun toString(): String = "ServiceToken(host=$host, clientId=$clientId)"
    }

    data class BrowserSession(
        override val host: String,
        val cookie: String,
        val expiresAtMs: Long? = null,
    ) : EdgeAccessConfig {
        override val headers: Map<String, String>
            get() = mapOf("Cookie" to "$COOKIE_NAME=$cookie")

        fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
            expiresAtMs != null && nowMs >= expiresAtMs

        override fun toJson(): JSONObject = JSONObject().apply {
            put("kind", KIND_BROWSER_SESSION)
            put("host", host.trim().lowercase(Locale.US))
            put("cookie", cookie)
            expiresAtMs?.let { put("expiresAt", it) }
        }

        override fun toString(): String =
            "BrowserSession(host=$host, expiresAtMs=$expiresAtMs)"

        companion object {
            const val COOKIE_NAME = "CF_Authorization"

            /**
             * Builds a [BrowserSession] from a raw `CF_Authorization` JWT cookie,
             * extracting its `exp` claim. Returns `null` if host is blank or no
             * valid JWT expiry is present.
             */
            fun fromCookie(host: String, cookie: String): BrowserSession? {
                val cleanHost = host.trim().lowercase(Locale.US)
                val cleanCookie = cookie.trim()
                if (cleanHost.isEmpty() || cleanCookie.isEmpty()) return null
                val expMs = decodeJwtExpiryMs(cleanCookie) ?: return null
                return BrowserSession(
                    host = cleanHost,
                    cookie = cleanCookie,
                    expiresAtMs = expMs,
                )
            }
        }
    }

    companion object {
        const val KIND_SERVICE_TOKEN = "service_token"
        const val KIND_BROWSER_SESSION = "browser_session"
        const val HEADER_CLIENT_ID = "CF-Access-Client-Id"
        const val HEADER_CLIENT_SECRET = "CF-Access-Client-Secret"

        fun fromJson(json: JSONObject, baseUrl: String? = null): EdgeAccessConfig? {
            val host = json.optNonBlankString("host")?.lowercase(Locale.US) ?: return null
            val kind = json.optNonBlankString("kind") ?: return null
            val parsed: EdgeAccessConfig? = when (kind) {
                KIND_SERVICE_TOKEN -> {
                    val id = json.optNonBlankString("clientId")
                    val secret = json.optNonBlankString("clientSecret")
                    if (id != null && secret != null) ServiceToken(host, id, secret) else null
                }
                KIND_BROWSER_SESSION, "browser", "cookie" -> {
                    val cookie = json.optNonBlankString("cookie")
                    if (cookie == null) {
                        null
                    } else {
                        val rawExp = if (json.isNull("expiresAt")) null else json.opt("expiresAt")
                        val expMs = when (rawExp) {
                            is Number -> rawExp.toLong()
                            is String -> rawExp.trim().toLongOrNull()
                            else -> null
                        } ?: decodeJwtExpiryMs(cookie)
                        BrowserSession(host = host, cookie = cookie, expiresAtMs = expMs)
                    }
                }
                else -> null
            }
            if (parsed == null) return null
            return if (baseUrl != null && !parsed.appliesTo(baseUrl)) null else parsed
        }

        fun parse(raw: String?, baseUrl: String? = null): EdgeAccessConfig? {
            if (raw.isNullOrBlank()) return null
            return try {
                fromJson(JSONObject(raw), baseUrl)
            } catch (_: Exception) {
                null
            }
        }

        internal fun decodeJwtExpiryMs(jwt: String): Long? {
            val parts = jwt.split('.')
            if (parts.size < 2) return null
            val payloadPart = parts[1].replace('-', '+').replace('_', '/')
            val padded = when (payloadPart.length % 4) {
                0 -> payloadPart
                2 -> "$payloadPart=="
                3 -> "$payloadPart="
                else -> return null
            }
            val bytes = padded.decodeBase64()?.toByteArray() ?: return null
            return try {
                val obj = JSONObject(String(bytes, Charsets.UTF_8))
                if (obj.isNull("exp")) return null
                val v = obj.opt("exp")
                val expSec = if (v is Number) {
                    v.toLong()
                } else if (v is String) {
                    v.trim().toLongOrNull()
                } else {
                    null
                } ?: return null
                expSec * 1000L
            } catch (_: Exception) {
                null
            }
        }
    }
}
