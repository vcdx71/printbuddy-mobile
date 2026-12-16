package tech.printbuddy.mobile.wear.data

import org.json.JSONObject
import java.net.URI

enum class AuthMode(val wireName: String) {
    NONE("none"),
    JWT("jwt"),
    API_KEY("apiKey");

    companion object {
        fun fromWire(value: String?): AuthMode? = entries.firstOrNull { it.wireName == value }
    }
}

data class ServerProfile(
    val baseUrl: String,
    val authMode: AuthMode,
    val label: String? = null,
) {
    val isDemo: Boolean get() = baseUrl.equals(DEMO_BASE_URL, ignoreCase = true)

    val displayName: String
        get() {
            val clean = label?.trim()
            if (!clean.isNullOrEmpty()) return clean
            return try {
                val uri = URI(baseUrl)
                val host = uri.host
                if (host.isNullOrBlank()) baseUrl
                else if (uri.port > 0 && uri.port != 80 && uri.port != 443) "$host:${uri.port}"
                else host
            } catch (_: Exception) {
                baseUrl
            }
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("baseUrl", baseUrl)
        put("authMode", authMode.wireName)
        if (!label.isNullOrBlank()) put("label", label)
    }

    companion object {
        const val DEMO_BASE_URL = "http://demo"

        fun demo(): ServerProfile = ServerProfile(
            baseUrl = DEMO_BASE_URL,
            authMode = AuthMode.NONE,
            label = "Demo (Printbuddy)",
        )

        fun fromJson(obj: JSONObject): ServerProfile? {
            val baseUrl = obj.optString("baseUrl").trim()
            if (baseUrl.isEmpty()) return null
            val mode = AuthMode.fromWire(obj.optString("authMode")) ?: AuthMode.NONE
            val label = obj.optString("label").takeIf { it.isNotBlank() }
            return ServerProfile(baseUrl = baseUrl, authMode = mode, label = label)
        }
    }
}

data class WatchThemeConfig(
    val accentSeed: Int? = null,
    val accentVariant: String? = null,
    val watchFace: Boolean = false,
)

data class CustomCaConfig(val name: String, val pem: String)

data class ClientCertConfig(val name: String, val dataBase64: String, val password: String)

sealed interface EdgeAccessConfig {
    val host: String

    fun appliesTo(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return false
        }
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals(host, ignoreCase = true)
    }

    data class ServiceToken(
        override val host: String,
        val clientId: String,
        val clientSecret: String,
    ) : EdgeAccessConfig

    data class BrowserSession(
        override val host: String,
        val cookie: String,
    ) : EdgeAccessConfig
}

data class WatchConfig(
    val profile: ServerProfile,
    val apiKey: String? = null,
    val jwt: String? = null,
    val username: String? = null,
    val password: String? = null,
    val theme: WatchThemeConfig = WatchThemeConfig(),
    val ca: CustomCaConfig? = null,
    val clientCert: ClientCertConfig? = null,
    val edge: EdgeAccessConfig? = null,
    val edgeRawJson: String? = null,
) {
    /** Same server and auth mode → silent credential/theme refresh; otherwise offer switch. */
    fun isSameServerAs(current: ServerProfile?): Boolean =
        current != null &&
            current.baseUrl == profile.baseUrl &&
            current.authMode == profile.authMode
}

/** Decodes `WatchConfigCodec` payloads sent by `lib/core/watch/watch_config_sync.dart`. */
object WatchConfigCodec {
    fun decode(map: Map<String, Any?>): WatchConfig? {
        val baseUrl = (map["baseUrl"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val mode = AuthMode.fromWire(map["authMode"] as? String) ?: return null
        val label = (map["label"] as? String)?.takeIf { it.isNotBlank() }
        val profile = ServerProfile(baseUrl = baseUrl, authMode = mode, label = label)

        val accentSeed = (map["accentSeed"] as? Number)?.toInt()
        val accentVariant = map["accentVariant"] as? String
        val watchFace = map["watchFace"] == true

        val caName = map["caName"] as? String
        val caPem = map["caPem"] as? String
        val ca = if (!caName.isNullOrBlank() && !caPem.isNullOrBlank()) {
            CustomCaConfig(caName, caPem)
        } else null

        val certName = map["certName"] as? String
        val certData = map["certData"] as? String
        val certPassword = map["certPassword"] as? String
        val cert = if (!certName.isNullOrBlank() && !certData.isNullOrBlank() && certPassword != null) {
            ClientCertConfig(certName, certData, certPassword)
        } else null

        val edgeRaw = map["edge"] as? String
        val edge = parseEdge(edgeRaw, baseUrl)

        return WatchConfig(
            profile = profile,
            apiKey = (map["apiKey"] as? String)?.takeIf { it.isNotEmpty() },
            jwt = (map["jwt"] as? String)?.takeIf { it.isNotEmpty() },
            username = (map["username"] as? String)?.takeIf { it.isNotEmpty() },
            password = map["password"] as? String,
            theme = WatchThemeConfig(accentSeed, accentVariant, watchFace),
            ca = ca,
            clientCert = cert,
            edge = edge,
            edgeRawJson = if (edge != null) edgeRaw else null,
        )
    }

    fun parseEdge(raw: String?, baseUrl: String): EdgeAccessConfig? {
        if (raw.isNullOrBlank()) return null
        return try {
            val json = JSONObject(raw)
            val host = json.optString("host").trim()
            if (host.isEmpty()) return null
            val kind = json.optString("kind")
            val parsed: EdgeAccessConfig? = when (kind) {
                "browser_session", "browser", "cookie" -> {
                    val cookie = json.optString("cookie").trim()
                    if (cookie.isEmpty()) null else EdgeAccessConfig.BrowserSession(host, cookie)
                }
                "service_token" -> {
                    val id = json.optString("clientId").trim()
                    val secret = json.optString("clientSecret").trim()
                    if (id.isNotEmpty() && secret.isNotEmpty()) EdgeAccessConfig.ServiceToken(host, id, secret) else null
                }
                else -> null
            }
            parsed?.takeIf { it.appliesTo(baseUrl) }
        } catch (_: Exception) {
            null
        }
    }
}
