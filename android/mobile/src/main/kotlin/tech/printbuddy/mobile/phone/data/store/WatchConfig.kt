package tech.printbuddy.mobile.phone.data.store

import kotlinx.serialization.Serializable
import tech.printbuddy.mobile.phone.data.net.WatchWireCodec
import tech.printbuddy.mobile.phone.ui.theme.AccentPreset

/**
 * Theme payload pushed to `:wear` over the Wear Data Layer.
 *
 * `:wear` reads ARGB32 [accentSeed] and [accentVariant] (`"tonalSpot"` or
 * `"monochrome"`), not preset names. Leave both `null` for the watch's default
 * Printbuddy cyan palette.
 */
@Serializable
data class WatchThemeConfig(
    val accentSeed: Int? = null,
    val accentVariant: String? = null,
    val watchFace: Boolean = false,
) {
    companion object {
        fun fromPreset(preset: AccentPreset, watchFace: Boolean = false): WatchThemeConfig =
            WatchThemeConfig(
                accentSeed = preset.watchAccentSeed,
                accentVariant = preset.watchAccentVariant,
                watchFace = watchFace,
            )

        fun fromSettings(settings: AppSettings): WatchThemeConfig =
            fromPreset(
                preset = settings.effectiveWatchAccent,
                watchFace = settings.watchThemeFollowsWatchFace,
            )
    }
}

/**
 * Phone-to-watch configuration snapshot carried on `DataClient` path
 * [WatchWireCodec.CONTEXT_PATH] (`"/watch_connectivity"`).
 */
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
    fun isSameServerAs(current: ServerProfile?): Boolean =
        current != null &&
            current.baseUrl == profile.baseUrl &&
            current.authMode == profile.authMode

    override fun toString(): String =
        "WatchConfig(baseUrl=${profile.baseUrl}, authMode=${profile.authMode.wireName}, " +
            "hasApiKey=${!apiKey.isNullOrEmpty()}, hasJwt=${!jwt.isNullOrEmpty()}, " +
            "hasLogin=${!username.isNullOrEmpty() && password != null}, " +
            "hasCa=${ca != null}, hasClientCert=${clientCert != null}, " +
            "hasEdge=${edge != null || !edgeRawJson.isNullOrBlank()})"
}

/**
 * Encodes and decodes [WatchConfig] maps matching `:wear`'s
 * `WatchConfigCodec.decode` and `lib/core/watch/watch_config_sync.dart`.
 *
 * Omitting `ca`, `clientCert`, or `edge` clears the corresponding credential on
 * the watch. Null values are never emitted because the Data Layer rejects them.
 */
object WatchConfigCodec {
    const val VERSION = 1

    private const val K_VERSION = "v"
    private const val K_BASE_URL = "baseUrl"
    private const val K_AUTH_MODE = "authMode"
    private const val K_LABEL = "label"
    private const val K_API_KEY = "apiKey"
    private const val K_JWT = "jwt"
    private const val K_USERNAME = "username"
    private const val K_PASSWORD = "password"
    private const val K_ACCENT_SEED = "accentSeed"
    private const val K_ACCENT_VARIANT = "accentVariant"
    private const val K_WATCH_FACE = "watchFace"
    private const val K_CA_NAME = "caName"
    private const val K_CA_PEM = "caPem"
    private const val K_CERT_NAME = "certName"
    private const val K_CERT_DATA = "certData"
    private const val K_CERT_PASSWORD = "certPassword"
    private const val K_EDGE = "edge"

    fun encode(config: WatchConfig): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        val profile = config.profile
        out[K_VERSION] = VERSION
        out[K_BASE_URL] = profile.baseUrl
        out[K_AUTH_MODE] = profile.authMode.wireName
        profile.label?.trim()?.takeIf { it.isNotEmpty() }?.let { out[K_LABEL] = it }

        when (profile.authMode) {
            AuthMode.API_KEY -> {
                config.apiKey?.takeIf { it.isNotEmpty() }?.let { out[K_API_KEY] = it }
            }
            AuthMode.JWT -> {
                config.jwt?.takeIf { it.isNotEmpty() }?.let { out[K_JWT] = it }
                if (!config.username.isNullOrEmpty() && config.password != null) {
                    out[K_USERNAME] = config.username
                    out[K_PASSWORD] = config.password
                }
            }
            AuthMode.NONE -> Unit
        }

        val seed = config.theme.accentSeed
        if (seed != null) {
            out[K_ACCENT_SEED] = seed
            out[K_ACCENT_VARIANT] =
                config.theme.accentVariant?.trim()?.takeIf { it.isNotEmpty() } ?: "tonalSpot"
        }
        if (config.theme.watchFace) {
            out[K_WATCH_FACE] = true
        }

        val ca = config.ca
        if (ca != null && ca.name.isNotBlank() && ca.pem.isNotBlank()) {
            out[K_CA_NAME] = ca.name
            out[K_CA_PEM] = ca.pem
        }

        val cert = config.clientCert
        if (cert != null && cert.name.isNotBlank() && cert.dataBase64.isNotBlank()) {
            out[K_CERT_NAME] = cert.name
            out[K_CERT_DATA] = cert.dataBase64
            out[K_CERT_PASSWORD] = cert.password
        }

        // Only forward an edge credential bound to this exact HTTPS server host.
        val edgeJson = config.edgeRawJson?.takeIf {
            EdgeAccessConfig.parse(it, profile.baseUrl) != null
        } ?: config.edge?.takeIf { it.appliesTo(profile.baseUrl) }?.toJsonString()
        if (edgeJson != null) {
            out[K_EDGE] = edgeJson
        }

        return out
    }

    fun encodeBytes(config: WatchConfig): ByteArray = WatchWireCodec.encodeMap(encode(config))

    fun decode(map: Map<String, Any?>): WatchConfig? {
        val baseUrl = (map[K_BASE_URL] as? String)?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        val mode = AuthMode.fromWire(map[K_AUTH_MODE] as? String) ?: return null
        val label = (map[K_LABEL] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        val profile = ServerProfile(baseUrl = baseUrl, authMode = mode, label = label)

        val accentSeed = (map[K_ACCENT_SEED] as? Number)?.toInt()
        val accentVariant = (map[K_ACCENT_VARIANT] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        val watchFace = map[K_WATCH_FACE] == true

        val caName = (map[K_CA_NAME] as? String)?.takeIf { it.isNotBlank() }
        val caPem = (map[K_CA_PEM] as? String)?.takeIf { it.isNotBlank() }
        val ca = if (caName != null && caPem != null) CustomCaConfig(caName, caPem) else null

        val certName = (map[K_CERT_NAME] as? String)?.takeIf { it.isNotBlank() }
        val certData = (map[K_CERT_DATA] as? String)?.takeIf { it.isNotBlank() }
        val certPassword = map[K_CERT_PASSWORD] as? String
        val cert = if (certName != null && certData != null && certPassword != null) {
            ClientCertConfig(certName, certData, certPassword)
        } else {
            null
        }

        val edgeRaw = map[K_EDGE] as? String
        val edge = parseEdge(edgeRaw, baseUrl)

        return WatchConfig(
            profile = profile,
            apiKey = (map[K_API_KEY] as? String)?.takeIf { it.isNotEmpty() },
            jwt = (map[K_JWT] as? String)?.takeIf { it.isNotEmpty() },
            username = (map[K_USERNAME] as? String)?.takeIf { it.isNotEmpty() },
            password = map[K_PASSWORD] as? String,
            theme = WatchThemeConfig(accentSeed, accentVariant, watchFace),
            ca = ca,
            clientCert = cert,
            edge = edge,
            edgeRawJson = if (edge != null) edgeRaw else null,
        )
    }

    fun parseEdge(raw: String?, baseUrl: String): EdgeAccessConfig? =
        EdgeAccessConfig.parse(raw, baseUrl)
}
